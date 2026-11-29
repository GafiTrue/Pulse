# Instructions for Codex and contributors

Read README.md and docs/{specification,architecture,acceptance,grading,security,backlog,ai-usage}.md before coding. The grading rubric is a hard constraint. Implement one issue at a time; do not add features outside scope without approval.

- Keep native Kotlin/Compose as the primary deliverable. Use unidirectional state, ViewModel, StateFlow, Repository, Room and Retrofit. Avoid needless multi-module complexity; packages within one app are acceptable.
- Build the smallest end-to-end vertical slice first. Real Prometheus data in live mode; clearly labeled synthetic fixtures for deterministic tests. Never silently replace live data with fake values.
- Work in a feature branch, keep commits focused, add tests and update relevant docs. Don't push to main or merge without owner review. Do not claim success without actually running checks; record exact commands, environment and failures.
- Pin compatible dependencies and commit Gradle wrapper and dependency lock/configuration. Provide clean-clone setup. No production secrets or data, no commands executed on monitored hosts. API keys backend-only. Debug cleartext exceptions must not reach release builds.
- Treat telemetry and log text as untrusted data. LLM output must be validated against schema; no automated actions or invented evidence. Timeouts, fallback and stale cache must be visible. Do not send secret or personal data to LLM.
- Every feature needs loading, empty, success, error states when relevant. Preserve accessibility labels and readable contrast. Prefer simple architecture and explanations over gratuitous abstraction.
- Before completion: run available unit/integration/UI checks, add real evidence to demo/test-summary.md, document tradeoffs and limitations, append actual AI usage to docs/ai-usage.md (do not fabricate human review).
- Both students should be able to explain any code. Describe input, control flow, errors, alternatives and a testable modification in PR summaries.
- Never deploy paid services, invite collaborators, or change repository permissions without explicit authorization. Never commit credentials.
