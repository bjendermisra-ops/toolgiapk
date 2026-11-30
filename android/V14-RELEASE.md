# V14 Android release checklist
Package: com.allinone.pdf.image.tools.calculator. The separate V14 test and live SWB files are delivered to the owner; the Java snapshots in this repository may be older.
- Test using the demo SWB first. Live requests require compatible Google Mobile Ads SDK and UMP SDK, consent and AdMob approval.
- Verify the existing Play signing identity, store title, version code (must exceed the existing release), Android target requirements and data safety before uploading. Do not change the signing key.
- Configure Google-optimized banner refresh and eCPM All prices if prioritizing fill. Check the actual account settings.
- app-ads.txt is hosted here; AdMob crawls the developer website registered in the store. Do not change the store website without owner review.
- Remote notifications require Firebase Android configuration for the exact package and an authenticated server for FCM HTTP v1. Never place server credentials in SWB, public repository or browser JavaScript.
- Static tools process files on device; the deployment is not a verified concurrency benchmark. Check transfer quotas, cache performance and device RAM with realistic workloads.
- V14 is a release candidate: Java parse and archive checks are not Android compilation or runtime tests.
