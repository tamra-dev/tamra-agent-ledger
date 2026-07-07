package com.example.agent;

import java.time.Instant;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** The two tools this agent can use. Ordinary Spring AI {@code @Tool} methods — no Tamra here. */
@Component
public class AgentTools {

    @Tool(description = "Return the current server time as an ISO-8601 UTC timestamp")
    public String currentTime() {
        return Instant.now().toString();
    }

    @Tool(description = "Add two integers and return the sum")
    public int add(@ToolParam(description = "first addend") int a,
            @ToolParam(description = "second addend") int b) {
        return a + b;
    }
}
