# Rules for AI Agents

1. **Source of truth**: `README.md` and `DECISIONS.md` are the source of truth for architecture, APIs, and conventions.
2. **Minimal changes**: Make the smallest change that satisfies the requirement. Do not refactor unrelated code.
3. **Regression tests**: Every bug fix needs a regression test that fails before the fix and passes after.
4. **Preserve tests**: Do not delete or weaken tests. To enable a `@Disabled` test, remove only the `@Disabled` annotation.
5. **Verify before proposing**: Run `mvn verify` from the repository root before proposing any change and report the actual result.
6. **Git hygiene**: Never commit secrets. Never merge directly to `main`; open a branch and a pull request.
