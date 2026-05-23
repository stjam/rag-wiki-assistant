package com.example.wiki;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class WikiAssistantApplication {
    public static void main(String[] args) {
        SpringApplication.run(WikiAssistantApplication.class, args);
    }
}
