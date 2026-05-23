'use strict';

const history = [];
let pollTimer = null;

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
    appendMessage('user', message, []);

    const thinkingEl = appendMessage('assistant', 'Думаю…', [], true);

    try {
        const res = await fetch('/api/chat', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ message, history: history.slice(-12) })
        });
        const data = await res.json();

        thinkingEl.remove();
        appendMessage('assistant', data.answer, data.sources || []);

        history.push({ role: 'user', content: message });
        history.push({ role: 'assistant', content: data.answer });
        if (history.length > 20) history.splice(0, 2);
    } catch (e) {
        thinkingEl.remove();
        appendMessage('assistant', 'Ошибка соединения с сервером.', []);
    }
}

function appendMessage(role, text, sources, thinking = false) {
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

// --- Init ---
startPolling();
