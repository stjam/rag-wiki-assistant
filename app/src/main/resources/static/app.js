'use strict';

const SESSIONS_KEY = 'wiki-chat-sessions';
const ACTIVE_SESSION_KEY = 'wiki-chat-active-session';

let sessions = [];
let activeId = null;
let pollTimer = null;

// --- Sessions ---

function loadSessions() {
    try {
        const raw = localStorage.getItem(SESSIONS_KEY);
        sessions = raw ? JSON.parse(raw) : [];
    } catch (e) {
        sessions = [];
    }
    if (sessions.length === 0) {
        sessions.push(createSession());
    }
    activeId = localStorage.getItem(ACTIVE_SESSION_KEY);
    if (!sessions.find(s => s.id === activeId)) {
        activeId = sessions[sessions.length - 1].id;
    }
}

function createSession() {
    return {
        id: 'sess-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 7),
        title: 'Новый чат',
        messages: []
    };
}

function getActiveSession() {
    return sessions.find(s => s.id === activeId);
}

function saveSessions() {
    localStorage.setItem(SESSIONS_KEY, JSON.stringify(sessions));
    localStorage.setItem(ACTIVE_SESSION_KEY, activeId);
}

function newSession() {
    const s = createSession();
    sessions.push(s);
    activeId = s.id;
    saveSessions();
    renderSessionList();
    renderMessages();
}

function switchSession(id) {
    if (id === activeId) return;
    activeId = id;
    saveSessions();
    renderSessionList();
    renderMessages();
}

function deleteSession(id) {
    sessions = sessions.filter(s => s.id !== id);
    if (sessions.length === 0) {
        sessions.push(createSession());
    }
    if (activeId === id) {
        activeId = sessions[sessions.length - 1].id;
    }
    saveSessions();
    renderSessionList();
    renderMessages();
}

function renderSessionList() {
    const list = document.getElementById('session-list');
    list.innerHTML = '';

    [...sessions].reverse().forEach(s => {
        const item = document.createElement('div');
        item.className = 'session-item' + (s.id === activeId ? ' active' : '');
        item.onclick = () => switchSession(s.id);

        const title = document.createElement('span');
        title.className = 'session-title';
        title.textContent = s.title;
        item.appendChild(title);

        const del = document.createElement('button');
        del.className = 'session-delete';
        del.textContent = '×';
        del.title = 'Удалить чат';
        del.onclick = (e) => { e.stopPropagation(); deleteSession(s.id); };
        item.appendChild(del);

        list.appendChild(item);
    });
}

function renderMessages() {
    const msgs = document.getElementById('messages');
    msgs.innerHTML = '';
    const session = getActiveSession();
    session.messages.forEach(m => appendMessageEl(m.role, m.text, m.sources || []));
}

// --- Stats polling ---

function startPolling() {
    if (pollTimer) return;
    pollStats();
    pollTimer = setInterval(pollStats, 2000);
}

async function pollStats() {
    try {
        const res = await fetch('/api/index/stats');
        if (!res.ok) return;
        const data = await res.json();
        updateStatusUI(data);
        if (data.status !== 'INDEXING') {
            clearInterval(pollTimer);
            pollTimer = null;
        }
    } catch (e) {}
}

function updateStatusUI(data) {
    const badge = document.getElementById('index-status');
    const stats = document.getElementById('index-stats');
    const source = document.getElementById('active-source');

    badge.className = 'status-badge status-' + (data.status || 'idle').toLowerCase();
    badge.textContent = statusLabel(data.status);

    stats.textContent = data.pageCount
        ? `${data.pageCount} стр. / ${data.chunkCount} чанков`
        : '';

    if (data.activeSource) {
        source.textContent = data.activeSource;
    }
}

function statusLabel(s) {
    const map = { IDLE: 'Ожидание', INDEXING: 'Индексируется…', READY: 'Готово', ERROR: 'Ошибка' };
    return map[s] || s;
}

// --- Chat ---

function handleKey(e) {
    if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        sendMessage();
    }
}

async function sendMessage() {
    const input = document.getElementById('input');
    const message = input.value.trim();
    if (!message) return;

    input.value = '';

    const session = getActiveSession();
    const historyPayload = session.messages
        .slice(-12)
        .map(m => ({ role: m.role, content: m.text }));

    const isFirstMessage = session.messages.length === 0;
    session.messages.push({ role: 'user', text: message, sources: [] });
    if (isFirstMessage) {
        session.title = message.length > 40 ? message.slice(0, 40) + '…' : message;
    }
    saveSessions();
    renderSessionList();
    appendMessageEl('user', message, []);

    const assistantEl = appendMessageEl('assistant', 'Думаю…', [], true);
    const state = { text: '', sources: [] };

    try {
        const res = await fetch('/api/chat/stream', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ message, history: historyPayload })
        });
        if (!res.ok || !res.body) throw new Error('bad response');

        const reader = res.body.getReader();
        const decoder = new TextDecoder();
        let buffer = '';

        while (true) {
            const { value, done } = await reader.read();
            if (done) break;
            buffer += decoder.decode(value, { stream: true });

            let sepIndex;
            while ((sepIndex = buffer.indexOf('\n\n')) !== -1) {
                const rawEvent = buffer.slice(0, sepIndex);
                buffer = buffer.slice(sepIndex + 2);
                handleStreamEvent(rawEvent, state, assistantEl);
            }
        }

        session.messages.push({ role: 'assistant', text: state.text, sources: state.sources });
        saveSessions();
    } catch (e) {
        updateBubbleText(assistantEl, 'Ошибка соединения с сервером.');
    }
}

// Разбирает один SSE-фрейм вида "event: token\ndata: \"...\"" — сервер шлёт данные
// как JSON-строку в одну строку, поэтому многострочный текст/переносы не ломают формат SSE.
function handleStreamEvent(rawEvent, state, assistantEl) {
    let eventName = 'message';
    let dataLine = '';
    for (const line of rawEvent.split('\n')) {
        if (line.startsWith('event:')) eventName = line.slice(6).trim();
        else if (line.startsWith('data:')) dataLine += line.slice(5).trim();
    }
    if (!dataLine) return;

    let payload;
    try { payload = JSON.parse(dataLine); } catch (e) { return; }

    if (eventName === 'sources') {
        state.sources = payload || [];
        renderSources(assistantEl, state.sources);
    } else if (eventName === 'token') {
        state.text += payload;
        updateBubbleText(assistantEl, state.text);
    } else if (eventName === 'error') {
        updateBubbleText(assistantEl, payload);
    }
}

function updateBubbleText(msgDiv, text) {
    const bubble = msgDiv.querySelector('.message-bubble');
    bubble.textContent = text;
    bubble.classList.remove('thinking');
    const msgs = document.getElementById('messages');
    msgs.scrollTop = msgs.scrollHeight;
}

function renderSources(msgDiv, sources) {
    const existing = msgDiv.querySelector('.sources-block');
    if (existing) existing.remove();
    if (!sources || sources.length === 0) return;

    const srcBlock = document.createElement('div');
    srcBlock.className = 'sources-block';
    const label = document.createElement('strong');
    label.textContent = 'Источники:';
    srcBlock.appendChild(label);
    sources.forEach(s => {
        const a = document.createElement('a');
        a.href = s.url;
        a.textContent = s.title;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        srcBlock.appendChild(a);
    });
    msgDiv.appendChild(srcBlock);
}

function appendMessageEl(role, text, sources, thinking = false) {
    const msgs = document.getElementById('messages');
    const msgDiv = document.createElement('div');
    msgDiv.className = 'message ' + role;

    const bubble = document.createElement('div');
    bubble.className = 'message-bubble' + (thinking ? ' thinking' : '');
    bubble.textContent = text;
    msgDiv.appendChild(bubble);

    if (sources && sources.length > 0) {
        const srcBlock = document.createElement('div');
        srcBlock.className = 'sources-block';
        const label = document.createElement('strong');
        label.textContent = 'Источники:';
        srcBlock.appendChild(label);
        sources.forEach(s => {
            const a = document.createElement('a');
            a.href = s.url;
            a.textContent = s.title;
            a.target = '_blank';
            a.rel = 'noopener noreferrer';
            srcBlock.appendChild(a);
        });
        msgDiv.appendChild(srcBlock);
    }

    msgs.appendChild(msgDiv);
    msgs.scrollTop = msgs.scrollHeight;
    return msgDiv;
}

// --- Reindex ---

async function reindex() {
    const btn = document.getElementById('btn-reindex');
    btn.disabled = true;
    try {
        await fetch('/api/index/reindex', { method: 'POST' });
        startPolling();
    } finally {
        setTimeout(() => { btn.disabled = false; }, 2000);
    }
}

// --- Confluence connect ---

async function connectConfluence() {
    const errEl = document.getElementById('cf-error');
    errEl.style.display = 'none';

    const config = {
        baseUrl: document.getElementById('cf-url').value.trim(),
        authType: document.getElementById('cf-auth-type').value,
        credential: document.getElementById('cf-token').value,
        spaceKeys: document.getElementById('cf-spaces').value
            .split(',').map(s => s.trim()).filter(Boolean)
    };

    if (!config.baseUrl) {
        errEl.textContent = 'Укажите URL Confluence';
        errEl.style.display = 'block';
        return;
    }

    try {
        const res = await fetch('/api/source/confluence', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify(config)
        });
        const data = await res.json();
        if (!res.ok) {
            errEl.textContent = data.error || 'Ошибка подключения';
            errEl.style.display = 'block';
        } else {
            startPolling();
        }
    } catch (e) {
        errEl.textContent = 'Ошибка сети';
        errEl.style.display = 'block';
    }
}

// --- Export upload ---

async function uploadExport() {
    const errEl = document.getElementById('upload-error');
    errEl.style.display = 'none';

    const fileInput = document.getElementById('export-file');
    if (!fileInput.files.length) {
        errEl.textContent = 'Выберите файл';
        errEl.style.display = 'block';
        return;
    }

    const formData = new FormData();
    formData.append('file', fileInput.files[0]);

    try {
        const res = await fetch('/api/source/upload-export', {
            method: 'POST',
            body: formData
        });
        const data = await res.json();
        if (!res.ok) {
            errEl.textContent = data.error || 'Ошибка загрузки';
            errEl.style.display = 'block';
        } else {
            startPolling();
        }
    } catch (e) {
        errEl.textContent = 'Ошибка сети';
        errEl.style.display = 'block';
    }
}

// --- Отладка: чанки и поиск ---

async function debugSearch() {
    const q = document.getElementById('dbg-query').value.trim();
    if (!q) return;
    const topK = document.getElementById('dbg-topk').value || 6;
    const minScore = document.getElementById('dbg-minscore').value || 0;
    const results = document.getElementById('debug-results');
    results.textContent = 'Ищу…';
    try {
        const res = await fetch(`/api/index/search?q=${encodeURIComponent(q)}&topK=${topK}&minScore=${minScore}`);
        if (!res.ok) throw new Error('bad response');
        const data = await res.json();
        renderDebugResults(data, true);
    } catch (e) {
        results.textContent = 'Ошибка запроса';
    }
}

async function debugListChunks() {
    const results = document.getElementById('debug-results');
    results.textContent = 'Загружаю…';
    try {
        const res = await fetch('/api/index/chunks?offset=0&limit=50');
        if (!res.ok) throw new Error('bad response');
        const data = await res.json();
        renderDebugResults(data, false);
    } catch (e) {
        results.textContent = 'Ошибка запроса';
    }
}

function renderDebugResults(items, withScore) {
    const results = document.getElementById('debug-results');
    results.innerHTML = '';
    if (!items || items.length === 0) {
        results.textContent = 'Пусто';
        return;
    }
    items.forEach(item => {
        const card = document.createElement('div');
        card.className = 'debug-chunk';

        const head = document.createElement('div');
        head.className = 'debug-chunk-head';
        head.textContent = withScore
            ? `${item.score.toFixed(3)} · ${item.title || 'Без названия'}`
            : `${item.title || 'Без названия'} (${item.textLength ?? item.text.length} симв.)`;
        card.appendChild(head);

        if (item.spaceKey) {
            const meta = document.createElement('div');
            meta.className = 'debug-chunk-meta';
            meta.textContent = item.spaceKey;
            card.appendChild(meta);
        }

        const text = document.createElement('div');
        text.className = 'debug-chunk-text';
        text.textContent = item.text.length > 300 ? item.text.slice(0, 300) + '…' : item.text;
        card.appendChild(text);

        results.appendChild(card);
    });
}

// --- Init ---
loadSessions();
renderSessionList();
renderMessages();
startPolling();
