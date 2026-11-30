# ToolGi Android — separate test app

Source website: bjendermisra-ops/Pdf, pinned at 940c879a9e28c69a2d0037d52cb6e9bbc2322244. No writes to the source repository or its existing Vercel project. The app uses source/ files copied into this repository and, until all are materialized, the same pinned public source at build time. No runtime dependency on the original website.

Build: npm install && npm run build. Vercel serves dist/ only. catalog.json declares candidate tools and search aliases. The build report at /catalog.json lists active and withheld tools. Legacy HTML is adapted during the build; unsafe/unavailable dependencies and known flawed conversions are withheld rather than silently published. Core PDF tools use a local PDF engine. No login, database, browser ads or analytics. Native demo ads/file saving belong to the separate SWB shell.

Test release only. Static checks are not a security audit; device testing, PDF parser hardening, financial formula and tool output verification, app notifications, signed updates and production ad settings are outstanding. Service-worker caching is best effort for previously visited tools.
