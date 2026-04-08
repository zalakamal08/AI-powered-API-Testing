package com.burpext.aiapitesting;

import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import com.burpext.aiapitesting.ui.MainTab;

/**
 * AiApiTestingExtension — Burp Suite extension entry point.
 *
 * Loaded by Burp Suite via reflection. No main() method.
 * The initialize() method is the single entry point.
 *
 * What this does:
 * 1. Names the extension in Burp's Extensions panel
 * 2. Creates the MainTab (which wires all components + registers proxy handlers)
 * 3. Registers the Swing tab with Burp's UI
 *
 * Stack:
 *   Burp Suite Montoya API 2024.7
 *   Java 17
 *   OpenAI GPT-4o for authorization analysis
 *   Persistent pentest memory at %APPDATA%\ai-api-testing\pentest_memory.json
 *
 * @see <a href="https://github.com/zalakamal08/AI-powered-API-Testing">GitHub</a>
 */
public class AiApiTestingExtension implements BurpExtension {

    @Override
    public void initialize(MontoyaApi api) {
        // Set extension name shown in Burp's Installed Extensions tab
        api.extension().setName("AI-Powered API Testing");

        try {
            // Create and wire all components
            MainTab tab = new MainTab(api);

            // Register our Swing tab in Burp's top-level navigation
            api.userInterface().registerSuiteTab("AI API Testing", tab.getUiComponent());

            api.logging().logToOutput("╔══════════════════════════════════════════════════╗");
            api.logging().logToOutput("║  AI-Powered API Testing Extension Loaded  v1.0  ║");
            api.logging().logToOutput("║  BOLA/IDOR Detection with GPT-4o + Memory Store  ║");
            api.logging().logToOutput("╚══════════════════════════════════════════════════╝");
            api.logging().logToOutput("Config: %APPDATA%\\ai-api-testing\\config.json");
            api.logging().logToOutput("Memory: %APPDATA%\\ai-api-testing\\pentest_memory.json");

        } catch (Exception e) {
            // Never crash Burp — catch everything at the top level
            api.logging().logToError("Failed to initialize AI-Powered API Testing: " + e.getMessage());
            api.logging().logToError(stackTraceToString(e));
        }
    }

    private String stackTraceToString(Exception e) {
        java.io.StringWriter sw = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }
}
