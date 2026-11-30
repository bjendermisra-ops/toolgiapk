# ToolGi Android — separate test app

Original ToolGi: bjendermisra-ops/Pdf, source snapshot 940c879a9e28c69a2d0037d52cb6e9bbc2322244. No writes were made to that repository or its Vercel project. All 89 candidate tool source files are materialized under source/. Future builds read only this repository for tool code; the original site is not a build or runtime dependency. External open-source dependencies may be downloaded at build time and are served locally at runtime.

Build: npm install && npm run build. Vercel serves dist/ only. catalog.json declares candidate tools and search aliases. The deployment report at /catalog.json lists active and withheld tools. Legacy HTML is adapted during the build; unsafe/unavailable dependencies and known flawed conversions are withheld rather than silently published. Core PDF tools use a local PDF engine. No login, database, browser ads or analytics. Native demo ads/file saving belong to the separate SWB shell.

Production URL (test workspace): https://toolgiapk.vercel.app/

Test release only. Static checks are not a security audit; device testing, PDF parser hardening, financial formula and tool output verification, app notifications, signed updates and production ad settings are outstanding. Service-worker caching is best effort for previously visited tools.
