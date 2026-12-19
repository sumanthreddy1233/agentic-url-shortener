import { defineConfig } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { resolve } from "node:path";

const java = process.env.JAVA_HOME
  ? '"' + resolve(process.env.JAVA_HOME, "bin/java") + '"'
  : "java";
const jar =
  "../orchestrator-service/target/orchestrator-service-0.1.0-SNAPSHOT.jar";
process.env.ENGINEER_PASSWORD ??= randomUUID();
process.env.REVIEWER_PASSWORD ??= randomUUID();

export default defineConfig({
  testDir: "./tests",
  outputDir: "../.local/dashboard-tests",
  timeout: 120000,
  expect: { timeout: 15000 },
  use: {
    actionTimeout: 15000,
    baseURL: "http://127.0.0.1:5173",
    channel: process.env.PW_CHANNEL || "chrome",
  },
  webServer: [
    {
      command:
        java +
        " -jar " +
        jar +
        " --server.address=127.0.0.1 --server.port=8080 --workflow.mode=replay",
      url: "http://127.0.0.1:8080/actuator/health",
      env: {
        WORKFLOW_DB_URL:
          "jdbc:h2:mem:dashboard;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        WORKFLOW_DB_USER: "sa",
        WORKFLOW_DB_PASSWORD: "",
        ENGINEER_PASSWORD: process.env.ENGINEER_PASSWORD,
        REVIEWER_PASSWORD: process.env.REVIEWER_PASSWORD,
      },
      timeout: 90000,
    },
    { command: "npm run preview", url: "http://127.0.0.1:5173" },
  ],
});
