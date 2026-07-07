package com.example.agent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * A small Spring AI agent. It has no idea Tamra exists — adding the
 * {@code tamra-spring-boot-starter} dependency is what makes every LLM call, tool call, and
 * human approval land in a tamper-evident ledger. The only Tamra symbol anywhere in this app
 * is {@code HumanApprovalRecorder}, used in {@link AgentController} to record an approval.
 */
@SpringBootApplication
public class AgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}
