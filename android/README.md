# Android integration

Use the separate ToolGi SWB development backup supplied to the owner. Its ToolGiConfig is set to the public application deployment, not the original ToolGi website. The native shell uses an origin-scoped WebMessagePort, native file picker, MediaStore Downloads/ToolGi, file history, native share, local save notification and Google demo banner/app-open units. The SWB has not been compiled or device-tested in this environment.

The Vercel web workspace does not contain the native executable or any Firebase credentials. Firebase push configuration requires a new Firebase Android app for com.toolgi.app. Update the native shell through Play Store releases whenever native code, permissions, or SDKs change. HTML tool changes can be deployed separately. Do not download executable Android code remotely.
