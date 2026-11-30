package com.toolgi.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.appopen.AppOpenAd;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Native host. Uses an exact-origin WebMessagePort, not a globally exposed JS interface. */
public final class ToolGiShell implements Application.ActivityLifecycleCallbacks {
    private static final WeakHashMap<Activity,ToolGiShell> HOSTS = new WeakHashMap<>();
    private static final int PICK=301, SAVE=302;
    private final Activity a;
    private final android.content.SharedPreferences prefs;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final LinearLayout root, body, adBox;
    private final WebView web;
    private final TextView header;
    private String nativeScreen="";
    private Uri noticeUri; private String noticeName,noticeMime;
    private boolean permissionInFlight=false;
    private int permissionChecks=0;
    private int pageEpoch=0; private boolean pageReady=false, startupAttempted=false;
    private android.net.ConnectivityManager connectivity;
    private android.net.ConnectivityManager.NetworkCallback networkCallback;
    private static final String STARTER_PATH="/offline-starter.html";
    private static final String NOTIF_PERMISSION="android.permission.POST_NOTIFICATIONS", DOWNLOAD_CHANNEL="toolgi_exports_v2", UPDATE_CHANNEL="toolgi_updates";
    private static final int BG=0xfffffcf0,PANEL=0xffffffff,INK=0xff101010,MUTED=0xff555555,ACCENT=0xffffe500;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Uri origin;
    private final boolean configured;
    private final Picker picker;
    private AdView banner;
    private AppOpenAd openAd;
    private long loadedAt, backgroundAt, suppressUntil;
    private boolean loadingAd, showingAd, ready, dead, home=true, active, busy, bannerLoaded;
    private WebMessagePort port;
    private File pendingFile, transfer;
    private String pendingName,pendingMime, transferName,transferMime;
    private OutputStream transferOut;
    private long transferBytes, expectedBytes, lastExportAt;
    private final Runnable transferTimeout=()->{abortTransfer();toast("Export timed out");};
    private static final long MAX_INPUT_BYTES=100L*1024*1024;
    private static final int MAX_INPUT_FILES=10;
    private static final long EXPORT_COOLDOWN_MS=2000;
    private ValueCallback<Uri[]> fileCallback;

    public static void install(Activity a) { if(!HOSTS.containsKey(a)) HOSTS.put(a,new ToolGiShell(a)); }
    public static boolean back(Activity a) { ToolGiShell s=HOSTS.get(a); return s!=null && s.onBack(); }
    private int dp(float v){return Math.round(v*a.getResources().getDisplayMetrics().density);}
    private TextView label(String s,int size){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setTextColor(INK);return t;}
    private android.graphics.drawable.GradientDrawable surface(int start,int end,int stroke,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{start,end});d.setCornerRadius(dp(radius));d.setStroke(dp(2),stroke);return d;}
    private Button button(String title, View.OnClickListener click){Button b=new Button(a);b.setText(title);b.setTextSize(12);b.setTextColor(INK);b.setAllCaps(false);b.setMinHeight(dp(48));b.setMinimumWidth(0);b.setPadding(dp(8),dp(4),dp(8),dp(4));b.setBackground(surface(PANEL,PANEL,INK,12));b.setOnClickListener(click);return b;}
    private void addAction(LinearLayout row,String text,View.OnClickListener click){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(3),dp(5),dp(3),0);row.addView(button(text,click),lp);}
    private LinearLayout card(LinearLayout host,int first,int second,int border){LinearLayout c=new LinearLayout(a);c.setOrientation(1);c.setPadding(dp(13),dp(13),dp(13),dp(13));c.setBackground(surface(PANEL,PANEL,INK,13));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(7),0,dp(7));host.addView(c,lp);return c;}
    private TextView heading(String text,int size){TextView t=label(text,size);t.setTypeface(android.graphics.Typeface.create("sans-serif-black",android.graphics.Typeface.NORMAL));t.setLetterSpacing(-0.025f);return t;}
    private TextView detail(String text){TextView t=label(text,13);t.setTextColor(MUTED);return t;}
    private String humanSize(long n){if(n<0)return "Size unavailable";return n>=1048576?String.format(Locale.US,"%.2f MB",n/1048576.0):String.format(Locale.US,"%.1f KB",n/1024.0);}
    private long fileSize(Uri u){try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getLong(0);}catch(Exception ignored){}return -1;}
    private String fileDate(long n){return n>0?new java.text.SimpleDateFormat("dd MMM yyyy · h:mm a",Locale.US).format(new Date(n)):"Saved file";}
    private String nativeType(String n){int i=n.lastIndexOf('.');return i<0?"FILE":n.substring(i+1).toUpperCase(Locale.ROOT);}
    private AlertDialog.Builder dialog(){return new AlertDialog.Builder(a,android.R.style.Theme_Material_Light_Dialog_Alert);}
    private void showDialog(AlertDialog.Builder b){AlertDialog d=b.create();d.show();if(d.getWindow()!=null)d.getWindow().setBackgroundDrawable(surface(PANEL,PANEL,INK,15));for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){Button x=d.getButton(which);if(x!=null)x.setTextColor(INK);}}

    private ToolGiShell(Activity activity){
        a=activity; a.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); prefs=a.getSharedPreferences("toolgi_shell",0);File[] stale=a.getCacheDir().listFiles();if(stale!=null)for(File f:stale){String n=f.getName();if((n.startsWith("export-")||n.startsWith("download-"))&&n.endsWith(".tmp")&&f.lastModified()<System.currentTimeMillis()-3600000L)f.delete();}
        Uri u=Uri.parse(ToolGiConfig.TOOL_HOME); configured="https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&!u.getHost().equalsIgnoreCase("toolgi.online")&&!u.getHost().equalsIgnoreCase("www.toolgi.online")&&u.getUserInfo()==null;
        origin=configured?Uri.parse("https://"+u.getHost()+(u.getPort()==-1?"":":"+u.getPort())):null;
        root=new LinearLayout(a);root.setOrientation(1);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets k=i.getInsets(WindowInsets.Type.ime());v.setPadding(x.left,x.top,x.right,Math.max(x.bottom,k.bottom));}else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        if(a.getActionBar()!=null)a.getActionBar().hide();if(a instanceof androidx.appcompat.app.AppCompatActivity){androidx.appcompat.app.ActionBar bar=((androidx.appcompat.app.AppCompatActivity)a).getSupportActionBar();if(bar!=null)bar.hide();}a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        a.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        // The web UI owns its own top bar. Do not add a second native toolbar.
        header=label("ToolGi",24);
        body=new LinearLayout(a);body.setOrientation(1);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        adBox=new LinearLayout(a);adBox.setGravity(Gravity.CENTER);adBox.setVisibility(View.GONE);root.addView(adBox,new LinearLayout.LayoutParams(-1,-2));
        // Use the real Sketchware main.xml WebView rather than leaving an empty editor layout.
        View editorView=a.findViewById(R.id.webview1);
        if(editorView instanceof WebView){web=(WebView)editorView;ViewParent parent=web.getParent();if(parent instanceof ViewGroup)((ViewGroup)parent).removeView(web);}else{web=new WebView(a);}
        a.setContentView(root);root.requestApplyInsets();configureWeb();
        Picker old=(Picker)a.getFragmentManager().findFragmentByTag("toolgi_picker");picker=old==null?new Picker():old;picker.owner=this;
        if(old==null)a.getFragmentManager().beginTransaction().add(picker,"toolgi_picker").commitNow();
        a.getApplication().registerActivityLifecycleCallbacks(this);
        createNotificationChannels(); startNetworkMonitor(); if(configured)openTools();else showHome(); initAds();
        root.postDelayed(()->checkNotificationStartup(),800);
    }
    private void clearBody(){if(web.getParent()==body){body.removeView(web);web.onPause();}body.removeAllViews();}
    private LinearLayout scrollBody(){ScrollView sc=new ScrollView(a);sc.setFillViewport(true);sc.setClipToPadding(false);LinearLayout l=new LinearLayout(a);l.setOrientation(1);l.setPadding(dp(14),dp(8),dp(14),dp(18));sc.addView(l);body.addView(sc,new LinearLayout.LayoutParams(-1,0,1));return l;}
    private LinearLayout nativePage(String title,String subtitle,String screen){nativeScreen=screen;home=false;closePort();web.stopLoading();clearBody();refreshBanner();LinearLayout l=scrollBody();LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);TextView mark=heading("T",25);mark.setGravity(Gravity.CENTER);mark.setTextColor(INK);mark.setBackground(surface(ACCENT,ACCENT,INK,12));top.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(46)));TextView brand=heading("  ToolGi",24);top.addView(brand,new LinearLayout.LayoutParams(0,dp(48),1));top.addView(button("Back",v->resumeTools()));l.addView(top);LinearLayout hero=card(l,0xff2a2b2f,0xff242529,0xff686965);hero.setBackground(surface(ACCENT,ACCENT,INK,13));hero.addView(heading(title,27));hero.addView(detail(subtitle));return l;}
    private final class NavIcon extends View {
        private final int kind; private final android.graphics.Paint p=new android.graphics.Paint(3);
        NavIcon(int k){super(a);kind=k;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);p.setColor(INK);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);android.graphics.Path path=new android.graphics.Path();switch(kind){case 0:path.moveTo(3,10);path.lineTo(12,3);path.lineTo(21,10);path.lineTo(21,21);path.lineTo(4,21);path.lineTo(4,10);c.drawPath(path,p);c.drawRect(9,14,15,21,p);break;case 1:for(int x:new int[]{3,14})for(int y:new int[]{3,14})c.drawRoundRect(x,y,x+7,y+7,1,1,p);break;case 2:path.moveTo(3,6);path.lineTo(10,6);path.lineTo(12,8);path.lineTo(21,8);path.lineTo(21,20);path.lineTo(3,20);path.close();c.drawPath(path,p);c.drawLine(3,11,21,11,p);break;case 3:c.drawCircle(12,12,9,p);c.drawLine(12,6,12,12,p);c.drawLine(12,12,17,15,p);break;default:c.drawCircle(12,12,7,p);c.drawCircle(12,12,2.5f,p);for(int i=0;i<8;i++){double t=i*Math.PI/4;c.drawLine(12+(float)Math.cos(t)*7,12+(float)Math.sin(t)*7,12+(float)Math.cos(t)*10,12+(float)Math.sin(t)*10,p);}break;}c.restore();}
    }
    private void navItem(LinearLayout nav,String title,int kind,boolean selected,View.OnClickListener click){LinearLayout item=new LinearLayout(a);item.setOrientation(1);item.setGravity(Gravity.CENTER);item.setPadding(dp(2),dp(5),dp(2),dp(5));item.setBackground(surface(selected?0xffff71c6:PANEL,selected?0xffff71c6:PANEL,INK,12));item.addView(new NavIcon(kind),new LinearLayout.LayoutParams(dp(24),dp(24)));TextView t=label(title,10);t.setGravity(Gravity.CENTER);item.addView(t,new LinearLayout.LayoutParams(-1,-2));item.setContentDescription(title);item.setFocusable(true);item.setClickable(true);item.setOnClickListener(click);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(56),1);lp.setMargins(dp(2),0,dp(2),0);nav.addView(item,lp);}
    private void nativeNav(){LinearLayout nav=new LinearLayout(a);nav.setPadding(dp(5),dp(5),dp(5),dp(6));nav.setBackgroundColor(0xffffffff);navItem(nav,"Home",0,false,v->openTools());navItem(nav,"Tools",1,false,v->openCatalog());navItem(nav,"My Files",2,nativeScreen.equals("files"),v->showFiles());navItem(nav,"Activity",3,nativeScreen.equals("activity"),v->showActivity());navItem(nav,"More",4,nativeScreen.equals("settings"),v->showSettings());body.addView(nav,new LinearLayout.LayoutParams(-1,-2));}

    private void showHome(){home=true;closePort();web.stopLoading();clearBody();header.setText("ToolGi");LinearLayout l=scrollBody();l.addView(label("Everyday tools",26));l.addView(label(configured?"Open the tool catalog or find your saved files.":"Development build · Connect the separate ToolGi app deployment to enable the tool catalog.",16));
        l.addView(button("Open tools",v->{if(configured)openTools();else toast("Tool catalog URL is not configured yet");}));
        l.addView(button("My saved files",v->showFiles()));l.addView(button("Share ToolGi",v->shareApp()));l.addView(button("Notification settings",v->notificationSettings()));
        l.addView(label("PDF • Image • Finance • Calculators • Text tools",14));refreshBanner();}
    private void showWeb(String url){home=false;nativeScreen="";clearBody();header.setText("Tools");body.addView(web,new LinearLayout.LayoutParams(-1,-1));web.onResume();if(url!=null)web.loadUrl(url);else if(trusted(web.getUrl()))connectPort();else web.loadUrl(ToolGiConfig.TOOL_HOME);refreshBanner();}
    private String starterUrl(){return ToolGiConfig.TOOL_HOME+"offline-starter.html";}
    private boolean starter(String u){return trusted(u)&&STARTER_PATH.equals(Uri.parse(u).getPath());}
    private boolean networkReady(){try{android.net.ConnectivityManager cm=a.getSystemService(android.net.ConnectivityManager.class);android.net.Network n=cm==null?null:cm.getActiveNetwork();android.net.NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);}catch(Exception e){return false;}}
    private void startNetworkMonitor(){try{connectivity=a.getSystemService(android.net.ConnectivityManager.class);if(connectivity==null)return;networkCallback=new android.net.ConnectivityManager.NetworkCallback(){@Override public void onAvailable(android.net.Network n){networkChanged();}@Override public void onLost(android.net.Network n){networkChanged();}@Override public void onCapabilitiesChanged(android.net.Network n,android.net.NetworkCapabilities c){networkChanged();}};connectivity.registerDefaultNetworkCallback(networkCallback);}catch(Exception e){networkCallback=null;}}
    private void networkChanged(){ui.post(()->{if(dead)return;if(!networkReady()){openAd=null;adBox.setVisibility(View.GONE);}refreshBanner();if(active&&networkReady())preload();});}
    private void showStarter(){if(dead||!configured)return;showWeb(starterUrl());}
    private void openTools(){if(!networkReady()&&!prefs.getBoolean("catalog_seen_v11",false))showStarter();else showWeb(ToolGiConfig.TOOL_HOME);}
    private void openCatalog(){if(!networkReady()&&!prefs.getBoolean("catalog_seen_v11",false))showStarter();else showWeb(ToolGiConfig.TOOL_HOME+"#view=all");}
    private void resumeTools(){showWeb(null);}
    private boolean trusted(String url){if(!configured||url==null)return false;try{Uri x=Uri.parse(url);return "https".equalsIgnoreCase(x.getScheme())&&origin.getHost().equalsIgnoreCase(x.getHost())&&origin.getPort()==x.getPort()&&x.getUserInfo()==null;}catch(Exception e){return false;}}
    // Older offline pages may predate the dedicated tool scroll surface.
    private void restoreToolScroll(WebView view,String url){
        if(!trusted(url) || !Uri.parse(url).getPath().startsWith("/tools/"))return;
        view.evaluateJavascript("(function(){if(!location.pathname.startsWith('/tools/')||!document.body||document.getElementById('tg-host-scroll'))return;"
            +"var style=document.createElement('style');style.id='tg-host-scroll';"
            +"style.textContent='html{height:100%!important;overflow:hidden!important}html>body.tg-tool{position:absolute!important;inset:0!important;height:100%!important;min-height:0!important;max-height:100%!important;overflow-x:hidden!important;overflow-y:auto!important;overscroll-behavior-y:contain}';"
            +"document.head.appendChild(style);})()",null);
    }
    private void configureWeb(){
        web.setOnLongClickListener(view -> true);
        web.setHapticFeedbackEnabled(false);
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setUseWideViewPort(true);s.setLoadWithOverviewMode(false);s.setSupportZoom(false);s.setBuiltInZoomControls(false);s.setDisplayZoomControls(false);web.setBackgroundColor(BG);s.setAllowFileAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setAllowContentAccess(true);WebView.setWebContentsDebuggingEnabled(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);s.setMediaPlaybackRequiresUserGesture(true);s.setSafeBrowsingEnabled(true);android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !trusted(r.getUrl().toString());}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                Uri x=r.getUrl();String scheme=x.getScheme();
                if("GET".equals(r.getMethod())&&starter(x.toString())){java.util.Map<String,String> headers=new java.util.HashMap<>();headers.put("Cache-Control","no-store");headers.put("X-Content-Type-Options","nosniff");headers.put("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src blob: data:; object-src 'none'; base-uri 'none'; form-action 'none'");return new WebResourceResponse("text/html","UTF-8",200,"OK",headers,new ByteArrayInputStream(ToolGiOffline.PAGE.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
                if(("https".equalsIgnoreCase(scheme)&&!trusted(x.toString()))||"http".equalsIgnoreCase(scheme)||"file".equalsIgnoreCase(scheme))return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
                return super.shouldInterceptRequest(v,r);
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap f){closePort();refreshBanner();pageReady=false;final int epoch=++pageEpoch;if(!trusted(url)){v.stopLoading();showHome();return;}if(!starter(url)){ui.postDelayed(()->{if(!dead&&!home&&web.getParent()==body&&epoch==pageEpoch&&!pageReady&&!starter(web.getUrl())){web.stopLoading();showStarter();}},9000);}}
            @Override public void onPageCommitVisible(WebView v,String url){if(trusted(url))pageReady=true;}
            @Override public void onPageFinished(WebView v,String url){if(trusted(url)&&!home){pageReady=true;restoreToolScroll(v,url);connectPort();String path=Uri.parse(url).getPath();if("/".equals(path)||"/index.html".equals(path)){v.evaluateJavascript("Boolean(document.querySelector('#status') && document.querySelector('#listing'))",value->{if("true".equals(value))prefs.edit().putBoolean("catalog_seen_v11",true).apply();});}}refreshBanner();}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()&&!starter(r.getUrl().toString())&&!dead){v.stopLoading();showStarter();}}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame()&&!starter(r.getUrl().toString())&&!dead){v.stopLoading();showStarter();}}
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){closePort();clearBody();new AlertDialog.Builder(a).setTitle("Tool engine stopped").setMessage("The document may be too large or damaged. Restart ToolGi and try a smaller file.").setPositiveButton("Restart",(d,w)->a.recreate()).setNegativeButton("Close",(d,w)->a.finish()).setOnCancelListener(d->a.finish()).show();return true;}
        });
        web.setWebChromeClient(new WebChromeClient(){@Override public boolean onJsAlert(WebView v,String url,String message,JsResult result){if(!trusted(url)){result.cancel();return true;}showDialog(dialog().setTitle("ToolGi").setMessage(message.length()>500?message.substring(0,500):message).setPositiveButton("OK",(d,w)->result.confirm()).setOnCancelListener(d->result.cancel()));return true;}@Override public boolean onJsConfirm(WebView v,String url,String message,JsResult result){
            if(!trusted(url)){result.cancel();return true;}
            showDialog(dialog().setTitle("ToolGi").setMessage(message)
                .setPositiveButton("OK",(d,w)->result.confirm())
                .setNegativeButton("Cancel",(d,w)->result.cancel())
                .setOnCancelListener(d->result.cancel()));
            return true;
        }
        @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){if(!trusted(v.getUrl())){cb.onReceiveValue(null);return true;}if(fileCallback!=null)fileCallback.onReceiveValue(null);fileCallback=cb;suppress();try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);String[] accept=p.getAcceptTypes();ArrayList<String> valid=new ArrayList<>();if(accept!=null)for(String item:accept)if(item!=null&&item.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_*-]+"))valid.add(item);if(valid.size()==1)i.setType(valid.get(0));else if(valid.size()>1)i.putExtra(Intent.EXTRA_MIME_TYPES,valid.toArray(new String[0]));i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,p.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);picker.startActivityForResult(i,PICK);}catch(Exception e){fileCallback=null;cb.onReceiveValue(null);toast("No file picker available");}return true;}});
        web.setDownloadListener((url,ua,disposition,mime,len)->{if(!trusted(web.getUrl()))return;if(url.startsWith("blob:")||url.startsWith("data:")){web.evaluateJavascript("window.ToolGiExportURL && window.ToolGiExportURL("+JSONObject.quote(url)+","+JSONObject.quote(URLUtil.guessFileName(url,disposition,mime))+","+JSONObject.quote(mime==null?"":mime)+")",null);}else if(trusted(url)){downloadHttps(url,URLUtil.guessFileName(url,disposition,mime),mime);}else toast("External download blocked");});
    }
    private void connectPort(){closePort();if(dead||!trusted(web.getUrl()))return;WebMessagePort[] pair=web.createWebMessageChannel();port=pair[0];port.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){@Override public void onMessage(WebMessagePort p,WebMessage msg){if(p==port&&!home&&trusted(web.getUrl()))handleMessage(msg.getData());}});
        web.evaluateJavascript("(function(){if(window.__tgInstalled)return;window.__tgInstalled=true;window.addEventListener('message',function(e){if(e.data!=='toolgi-port'||!e.ports.length)return;const p=e.ports[0];window.ToolGiNavigate=function(action){if(['files','settings','notifications','share-app'].includes(action))p.postMessage(JSON.stringify({type:'navigate',action:action}));};window.ToolGiSave=async function(blob,name){if(window.__tgExporting)throw Error('Export already running');if(!(blob instanceof Blob))throw Error('Blob required');if(blob.size>52428800)throw Error('File exceeds 50 MB');window.__tgExporting=true;try{p.postMessage(JSON.stringify({type:'start',name:name||'file',mime:blob.type||'application/octet-stream',size:blob.size}));for(let i=0;i<blob.size;i+=98304){const bytes=new Uint8Array(await blob.slice(i,i+98304).arrayBuffer());let str='';for(let j=0;j<bytes.length;j+=8192)str+=String.fromCharCode.apply(null,bytes.subarray(j,j+8192));p.postMessage(JSON.stringify({type:'chunk',data:btoa(str)}));}p.postMessage(JSON.stringify({type:'end'}));}finally{window.__tgExporting=false;}};window.ToolGiExportURL=async function(url,name,mime){try{const res=await fetch(url);let b=await res.blob();if(mime&&!b.type)b=new Blob([b],{type:mime});await window.ToolGiSave(b,name);}catch(e){alert('Could not export file');}};document.dispatchEvent(new Event('toolgi-ready'));});document.addEventListener('click',function(e){const t=e.target.closest&&e.target.closest('a[download]');if(!t||!window.ToolGiExportURL)return;if(t.href.startsWith('blob:')||t.href.startsWith('data:')){e.preventDefault();window.ToolGiExportURL(t.href,t.download,'');}},true);})();",ignored->{if(port==pair[0]&&trusted(web.getUrl()))web.postWebMessage(new WebMessage("toolgi-port",new WebMessagePort[]{pair[1]}),origin);else pair[1].close();});
    }
    private void closePort(){if(port!=null){try{port.close();}catch(Exception ignored){}port=null;} if(transfer!=null)abortTransfer();}
    private void handleMessage(String raw){if(raw==null||raw.length()>150000)return;try{JSONObject m=new JSONObject(raw);switch(m.optString("type")){
        case "navigate": if(busy||transfer!=null||!active)return;String action=m.optString("action");if(action.equals("files"))showFiles();else if(action.equals("settings"))showSettings();else if(action.equals("notifications"))showActivity();else if(action.equals("share-app"))shareApp();return;
        case "start": if(SystemClock.elapsedRealtime()-lastExportAt<EXPORT_COOLDOWN_MS||busy||transfer!=null){toast("Finish the current export first");return;}long size=m.optLong("size",-1);if(size<0||size>ToolGiConfig.MAX_EXPORT_BYTES){toast("Unsupported export size");return;}transferName=safeName(m.optString("name"));transferMime=safeMime(m.optString("mime"));transfer=File.createTempFile("export-",".tmp",a.getCacheDir());transferOut=new BufferedOutputStream(new FileOutputStream(transfer));transferBytes=0;expectedBytes=size;lastExportAt=SystemClock.elapsedRealtime();ui.postDelayed(transferTimeout,60000);break;
        case "chunk": if(transferOut==null)return;String encoded=m.getString("data");if(encoded.length()>131072)throw new IOException("chunk too large");byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);if(bytes.length==0||bytes.length>98304||transferBytes+bytes.length>expectedBytes)throw new IOException("too large");transferOut.write(bytes);transferBytes+=bytes.length;break;
        case "end": if(transferOut==null)return;if(transferBytes!=expectedBytes)throw new IOException("incomplete export");transferOut.close();File f=transfer;String n=transferName,t=transferMime;transfer=null;transferOut=null;ui.removeCallbacks(transferTimeout);downloadExport(f,n,t);break;
    }}catch(Exception e){abortTransfer();toast("Export failed");}}
    private void abortTransfer(){ui.removeCallbacks(transferTimeout);try{if(transferOut!=null)transferOut.close();}catch(Exception ignored){}if(transfer!=null)transfer.delete();transfer=null;transferOut=null;}
    private String safeName(String n){n=n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(n.isEmpty()||n.equals(".")||n.equals(".."))n="toolgi-file";return n.length()>150?n.substring(0,150):n;}
    private String safeMime(String m){return m!=null&&m.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")?m:"application/octet-stream";}
    private void testExport(){if(busy)return;try{File f=File.createTempFile("export-",".tmp",a.getCacheDir());try(OutputStream out=new FileOutputStream(f)){out.write("ToolGi native file export test\n".getBytes("UTF-8"));}saveTemp(f,"toolgi-test.txt","text/plain");}catch(Exception e){toast("Unable to create test file");}}
    private void downloadHttps(String url,String name,String mime){if(busy||transfer!=null)return;busy=true;suppress();io.execute(()->{File f=null;try{f=File.createTempFile("download-",".tmp",a.getCacheDir());HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);if(c.getResponseCode()!=200)throw new IOException("HTTP");try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(f)){copy(in,out,ToolGiConfig.MAX_EXPORT_BYTES);}}finally{c.disconnect();}File done=f;ui.post(()->{busy=false;if(dead)done.delete();else downloadExport(done,safeName(name),safeMime(mime));});}catch(Exception e){if(f!=null)f.delete();ui.post(()->{busy=false;toast("Download failed");});}});}
    private void saveTemp(File f,String name,String mime){if(busy){f.delete();toast("Another save is running");return;}busy=true;suppress();if(Build.VERSION.SDK_INT>=29){io.execute(()->{Uri u=null;try{ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,name);v.put(MediaStore.MediaColumns.MIME_TYPE,mime);v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/ToolGi/");v.put(MediaStore.MediaColumns.IS_PENDING,1);u=a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);if(u==null)throw new IOException("insert failed");try(InputStream in=new FileInputStream(f);OutputStream out=a.getContentResolver().openOutputStream(u,"w")){if(out==null)throw new IOException("output");copy(in,out,ToolGiConfig.MAX_EXPORT_BYTES);}ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);if(a.getContentResolver().update(u,done,null,null)<1)throw new IOException("publish");Uri result=u;ui.post(()->saved(result,name,mime));}catch(Exception e){if(u!=null)try{a.getContentResolver().delete(u,null,null);}catch(Exception ignored){}ui.post(()->{busy=false;toast("Could not save file");});}finally{f.delete();}});}else{pendingFile=f;pendingName=name;pendingMime=mime;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime);i.putExtra(Intent.EXTRA_TITLE,name);try{picker.startActivityForResult(i,SAVE);}catch(Exception e){pendingFile=null;f.delete();busy=false;toast("No document picker");}}}
    private static void copy(InputStream in,OutputStream out,long max)throws IOException{byte[] b=new byte[32768];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("size limit");out.write(b,0,n);}}
    private void result(int req,int code,Intent data){if(req==PICK){ValueCallback<Uri[]> cb=fileCallback;fileCallback=null;if(cb!=null){Uri[] picked=WebChromeClient.FileChooserParams.parseResult(code,data);final String page=web.getUrl();final WebMessagePort oldPort=port;if(picked==null){cb.onReceiveValue(null);return;}io.execute(()->{Uri[] checked=validatePicked(picked);ui.post(()->{if(dead||home||port!=oldPort||!trusted(web.getUrl())||!Objects.equals(page,web.getUrl())){cb.onReceiveValue(null);return;}cb.onReceiveValue(checked);if(checked==null)toast("Unsupported, inaccessible or oversized file");});});}return;}if(req!=SAVE||pendingFile==null)return;File f=pendingFile;pendingFile=null;String n=pendingName,m=pendingMime;Uri u=code==Activity.RESULT_OK&&data!=null?data.getData():null;if(u==null||!externalContent(u,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)){f.delete();busy=false;toast("Invalid save destination");return;}try{a.getContentResolver().takePersistableUriPermission(u,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}catch(Exception ignored){}io.execute(()->{try(InputStream in=new FileInputStream(f);OutputStream out=a.getContentResolver().openOutputStream(u,"w")){if(out==null)throw new IOException("output");copy(in,out,ToolGiConfig.MAX_EXPORT_BYTES);ui.post(()->saved(u,n,m));}catch(Exception e){ui.post(()->{busy=false;toast("Could not save file");});}finally{f.delete();}});}
    private boolean externalContent(Uri u,int grant){
        if(u==null||!"content".equalsIgnoreCase(u.getScheme())||u.getAuthority()==null)return false;
        try{android.content.pm.ProviderInfo p=a.getPackageManager().resolveContentProvider(u.getAuthority(),0);
            if(p!=null&&p.applicationInfo.uid==a.getApplicationInfo().uid)return false;
            if(u.getAuthority().equals(a.getPackageName())||u.getAuthority().startsWith(a.getPackageName()+"."))return false;
            return a.checkUriPermission(u,android.os.Process.myPid(),android.os.Process.myUid(),grant)==PackageManager.PERMISSION_GRANTED;
        }catch(Exception e){return false;}
    }
    private Uri[] validatePicked(Uri[] items){
        if(items.length==0||items.length>MAX_INPUT_FILES)return null;
        long total=0;long deadline=SystemClock.elapsedRealtime()+30000;for(Uri u:items){if(!externalContent(u,Intent.FLAG_GRANT_READ_URI_PERMISSION))return null;
            try(InputStream in=a.getContentResolver().openInputStream(u)){if(in==null)return null;byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){total+=n;if(total>MAX_INPUT_BYTES||SystemClock.elapsedRealtime()>deadline)return null;}}
            catch(Exception e){return null;}
        }return items;
    }
    private boolean safeExport(File f,String n,String m){
        String lower=n.toLowerCase(Locale.ROOT);String ext=lower.contains(".")?lower.substring(lower.lastIndexOf('.')+1):"";
        if(!Arrays.asList("pdf","png","jpg","jpeg","webp","gif","bmp","txt","csv","json","xml","docx","xlsx","pptx","zip","mp3","wav","mp4","webm","ogg","m4a","ico").contains(ext))return false;
        if(m.equalsIgnoreCase("text/html")||m.equalsIgnoreCase("application/vnd.android.package-archive")||m.toLowerCase(Locale.ROOT).contains("javascript"))return false;
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[16];int count=in.read(b);if(count<=0)return Arrays.asList("txt","csv").contains(ext);
            if(ext.equals("pdf"))return count>=5&&b[0]=='%'&&b[1]=='P'&&b[2]=='D'&&b[3]=='F'&&b[4]=='-';
            if(ext.equals("png"))return count>=8&&(b[0]&255)==137&&b[1]=='P'&&b[2]=='N'&&b[3]=='G'&&b[4]==13&&b[5]==10&&b[6]==26&&b[7]==10;
            if(ext.equals("jpg")||ext.equals("jpeg"))return count>=3&&(b[0]&255)==255&&(b[1]&255)==216&&(b[2]&255)==255;
            if(ext.equals("webp"))return count>=12&&b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='E'&&b[10]=='B'&&b[11]=='P';
            if(Arrays.asList("docx","xlsx","pptx","zip").contains(ext))return count>=4&&b[0]=='P'&&b[1]=='K'&&((b[2]==3&&b[3]==4)||(b[2]==5&&b[3]==6));
            return true;
        }catch(IOException e){return false;}
    }
    private String outputMime(String name){String n=name.toLowerCase(Locale.ROOT);String ext=n.contains(".")?n.substring(n.lastIndexOf('.')+1):"";switch(ext){case "pdf":return "application/pdf";case "jpg":case "jpeg":return "image/jpeg";case "png":return "image/png";case "webp":return "image/webp";case "gif":return "image/gif";case "bmp":return "image/bmp";case "txt":return "text/plain";case "csv":return "text/csv";case "json":return "application/json";case "xml":return "application/xml";case "docx":return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";case "xlsx":return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";case "pptx":return "application/vnd.openxmlformats-officedocument.presentationml.presentation";case "zip":return "application/zip";case "ico":return "image/x-icon";case "mp3":return "audio/mpeg";case "wav":return "audio/wav";case "mp4":return "video/mp4";case "webm":return "video/webm";case "ogg":return "audio/ogg";case "m4a":return "audio/mp4";default:return "application/octet-stream";}}
    private String meaningfulName(String n){String ext=n.lastIndexOf('.')>=0?n.substring(n.lastIndexOf('.')):"";String stem=ext.isEmpty()?n:n.substring(0,n.length()-ext.length());if(stem.matches("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")||stem.equalsIgnoreCase("file")||stem.equalsIgnoreCase("download")||stem.equalsIgnoreCase("toolgi-file")){String slug="file";try{String path=Uri.parse(web.getUrl()).getPath();if(path!=null&&path.startsWith("/tools/"))slug=path.substring(7).replace(".html","").replace('-','_');}catch(Exception ignored){}stem="ToolGi_"+slug+"_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());}return safeName(stem+ext);}
    private void downloadExport(File f,String n,String m){
        if(dead||home||!active||busy||!safeExport(f,n,m)){f.delete();toast("Export blocked: invalid format or inactive tool");return;}
        saveTemp(f,meaningfulName(n),outputMime(n));
    }
    private JSONArray history(){try{return new JSONArray(prefs.getString("files","[]"));}catch(Exception e){return new JSONArray();}}
    private String displayName(Uri u,String fallback){try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return fallback;}
    private void saved(Uri u,String name,String mime){busy=false;String actual=displayName(u,name);long bytes=fileSize(u);try{JSONArray old=history(),fresh=new JSONArray();JSONObject row=new JSONObject();row.put("uri",u.toString());row.put("name",actual);row.put("mime",mime);row.put("size",bytes);row.put("time",System.currentTimeMillis());fresh.put(row);for(int i=0;i<Math.min(old.length(),499);i++)fresh.put(old.getJSONObject(i));prefs.edit().putString("files",fresh.toString()).apply();}catch(Exception ignored){}if(dead)return;notifySaved(u,actual,mime);toast("Downloaded: "+actual);requestSaveNotifications(u,actual,mime);}
    private void fileCards(LinearLayout l,boolean activity){JSONArray h=history();if(h.length()==0){LinearLayout empty=card(l,0xff2a2b2f,0xff242529,0xff686965);empty.addView(heading(activity?"No activity yet":"No saved files yet",19));empty.addView(detail("Your completed exports will appear here."));empty.addView(button("Explore tools",v->openTools()));return;}for(int i=0;i<h.length();i++){JSONObject r=h.optJSONObject(i);if(r==null)continue;Uri u=Uri.parse(r.optString("uri"));String n=r.optString("name"),m=r.optString("mime");if(!"content".equals(u.getScheme()))continue;String typ=nativeType(n);int tone=m.startsWith("image/")?0xff4540aa:m.equals("application/pdf")?0xff8a2358:0xff79501e;int edge=m.startsWith("image/")?0xff7c82fa:m.equals("application/pdf")?0xffef63ad:0xffffb452;LinearLayout c=card(l,tone,0xff21143e,edge);LinearLayout line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);TextView icon=heading(typ,13);icon.setGravity(Gravity.CENTER);icon.setBackground(surface(0xff00dda4,0xff00dda4,INK,10));line.addView(icon,new LinearLayout.LayoutParams(dp(52),dp(52)));LinearLayout words=new LinearLayout(a);words.setOrientation(1);words.setPadding(dp(10),0,0,0);words.addView(heading(activity?"File saved successfully":n,15));if(activity)words.addView(detail(n));long bytes=r.optLong("size",-1);if(bytes<0)bytes=fileSize(u);words.addView(detail(humanSize(bytes)+" · "+fileDate(r.optLong("time",0))));line.addView(words,new LinearLayout.LayoutParams(0,-2,1));c.addView(line);LinearLayout actions=new LinearLayout(a);addAction(actions,"Open",v->open(u,m));addAction(actions,"Share",v->share(u,m));if(!activity){addAction(actions,"Rename",v->renameFile(u,n));addAction(actions,"Remove",v->showDialog(dialog().setTitle("Manage saved file").setMessage("Remove only from history, or delete the actual file from storage?").setPositiveButton("Delete file",(d,w)->deleteFile(u)).setNeutralButton("History only",(d,w)->{removeHistory(u);showFiles();}).setNegativeButton("Cancel",null)));}c.addView(actions);}}
    private void showFiles(){LinearLayout l=nativePage("My Files","Your downloaded files, organized and ready to use.","files");LinearLayout storage=card(l,0xff303036,0xff232428,0xffff897a);storage.addView(detail("Storage location"));storage.addView(heading(Build.VERSION.SDK_INT>=29?"Downloads/ToolGi":"Chosen document location",18));storage.addView(detail(history().length()+" saved file records"));l.addView(heading("Saved downloads",20));fileCards(l,false);nativeNav();}
    private void showActivity(){LinearLayout l=nativePage("Notifications & activity","Actual file exports and device notification settings.","activity");LinearLayout c=card(l,0xff292e29,0xff232428,0xffd7ff55);c.addView(heading(notificationsEnabled()?"File notifications enabled":"File notifications disabled",17));c.addView(detail("Android controls permission and notification channels."));c.addView(button("Enable / manage notifications",v->notificationSettings()));c.addView(button("Download pop-up settings",v->downloadAlertSettings()));c.addView(button("Send test notification",v->testNotification()));l.addView(heading("Recent activity",20));fileCards(l,true);nativeNav();}
    private void showSettings(){LinearLayout l=nativePage("Settings","Manage file downloads, alerts and privacy.","settings");LinearLayout c=card(l,0xff363039,0xff232428,0xffb9a0ff);c.addView(heading("Notifications",18));c.addView(detail(noticeStatus()));c.addView(button("Enable / manage notifications",v->notificationSettings()));c.addView(button("Download pop-up settings",v->downloadAlertSettings()));c.addView(button("Send test notification",v->testNotification()));c.addView(detail("Remote announcements: Firebase setup required."));LinearLayout invite=card(l,0xff2b245f,0xff232428,0xff9770dc);invite.addView(heading("Share ToolGi",18));invite.addView(detail("Send the ToolGi link to friends and family."));invite.addView(button("Share app",v->shareApp()));LinearLayout off=card(l,0xff363039,0xff232428,0xffb9a0ff);off.addView(heading("Offline & data",18));off.addView(detail(networkReady()?"Internet available. Download optional packs on Wi-Fi.":"Offline mode. Built-in tools are available now."));off.addView(button("Open built-in offline tools",v->showStarter()));off.addView(button("Download / manage offline packs",v->showWeb(ToolGiConfig.TOOL_HOME+"offline.html")));LinearLayout f=card(l,0xff1d4068,0xff1c153b,0xff608cea);f.addView(heading("File management",18));f.addView(detail("Descriptive names · saved to Downloads/ToolGi on Android 10+"));f.addView(button("Open My Files",v->showFiles()));LinearLayout p=card(l,0xff3d2569,0xff1b1234,0xff9b65dc);p.addView(heading("Privacy & security",18));p.addView(detail("Supported tools process files on-device. Downloads require confirmation."));p.addView(button("Privacy notice",v->{openTools();web.loadUrl(ToolGiConfig.TOOL_HOME+"privacy.html");}));p.addView(button("About ToolGi",v->showDialog(dialog().setTitle("ToolGi Cosmic").setMessage("Android development build 1.0.12. Google demo ads. No account required.").setPositiveButton("OK",null))));nativeNav();}
    private void renameFile(Uri u,String old){int dot=old.lastIndexOf('.');if(dot<0){toast("Unsupported file name");return;}String ext=old.substring(dot);EditText edit=new EditText(a);edit.setSingleLine(true);edit.setTextColor(INK);edit.setText(old.substring(0,dot));edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});showDialog(dialog().setTitle("Rename file").setView(edit).setPositiveButton("Rename",(d,w)->{String n=edit.getText().toString().trim();if(n.isEmpty()){toast("Enter a file name");return;}try{ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,safeName(n+ext));if(a.getContentResolver().update(u,v,null,null)<1)throw new IOException("rename");JSONArray h=history();for(int i=0;i<h.length();i++){JSONObject r=h.optJSONObject(i);if(r!=null&&u.toString().equals(r.optString("uri")))r.put("name",displayName(u,safeName(n+ext)));}prefs.edit().putString("files",h.toString()).apply();showFiles();}catch(Exception e){toast("This storage provider does not allow rename");}}).setNegativeButton("Cancel",null));}
    private void deleteFile(Uri u){try{if(a.getContentResolver().delete(u,null,null)<1)throw new IOException("delete");removeHistory(u);showFiles();}catch(Exception e){toast("File could not be deleted by ToolGi. Use your file manager.");}}
    private void removeHistory(Uri u){try{JSONArray old=history(),fresh=new JSONArray();for(int i=0;i<old.length();i++){JSONObject row=old.optJSONObject(i);if(row!=null&&!u.toString().equals(row.optString("uri")))fresh.put(row);}prefs.edit().putString("files",fresh.toString()).apply();}catch(Exception ignored){}}
    private void open(Uri u,String m){suppress();try{Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(u,safeMime(m));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(i);}catch(Exception e){toast("File unavailable or no compatible viewer");}}
    private void share(Uri u,String m){suppress();try{Intent i=new Intent(Intent.ACTION_SEND);i.setType(safeMime(m));i.putExtra(Intent.EXTRA_STREAM,u);i.setClipData(ClipData.newRawUri("ToolGi file",u));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(Intent.createChooser(i,"Share file"));}catch(Exception e){toast("Unable to share file");}}
    private boolean declaresNotificationPermission(){if(Build.VERSION.SDK_INT<33)return true;try{android.content.pm.PackageInfo pi=a.getPackageManager().getPackageInfo(a.getPackageName(),PackageManager.GET_PERMISSIONS);return pi.requestedPermissions!=null&&java.util.Arrays.asList(pi.requestedPermissions).contains(NOTIF_PERMISSION);}catch(Exception e){return false;}}
    private String noticeStatus(){if(!declaresNotificationPermission())return "Permission missing in compiled manifest";if(!permissionGranted())return "Android notification permission not granted";if(!notificationsEnabled())return "Downloads channel or app notifications disabled";return downloadImportance()>=NotificationManager.IMPORTANCE_HIGH?"Download pop-ups enabled (subject to Android settings)":"Notifications enabled. Turn on pop-up alerts in download settings.";}
    private boolean permissionGranted(){return Build.VERSION.SDK_INT<33||a.checkSelfPermission(NOTIF_PERMISSION)==PackageManager.PERMISSION_GRANTED;}
    private boolean channelEnabled(String channel){try{NotificationManager nm=a.getSystemService(NotificationManager.class);if(nm==null||!permissionGranted()||!nm.areNotificationsEnabled())return false;NotificationChannel c=nm.getNotificationChannel(channel);return c!=null&&c.getImportance()!=NotificationManager.IMPORTANCE_NONE;}catch(Exception e){android.util.Log.w("ToolGiNotifications","Notification status unavailable",e);return false;}}
    private boolean notificationsEnabled(){return channelEnabled(DOWNLOAD_CHANNEL);}
    private int downloadImportance(){try{NotificationManager nm=a.getSystemService(NotificationManager.class);NotificationChannel c=nm==null?null:nm.getNotificationChannel(DOWNLOAD_CHANNEL);return c==null?NotificationManager.IMPORTANCE_NONE:c.getImportance();}catch(Exception e){return NotificationManager.IMPORTANCE_NONE;}}
    private void downloadAlertSettings(){suppress();if(!permissionGranted()){notificationSettings();return;}try{Intent i=new Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,a.getPackageName());i.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID,DOWNLOAD_CHANNEL);a.startActivity(i);}catch(Exception e){openAndroidNotificationSettings();}}
    private void shareApp(){suppress();try{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_SUBJECT,"ToolGi - Everyday tools");i.putExtra(Intent.EXTRA_TEXT,"Try ToolGi! Compress photos, resize images, convert PDFs and use everyday calculators in one place.\n"+ToolGiConfig.SHARE_URL);a.startActivity(Intent.createChooser(i,"Share ToolGi"));}catch(Exception e){toast("Unable to open share menu");}}
    private void createNotificationChannels(){try{NotificationManager nm=a.getSystemService(NotificationManager.class);if(nm==null)return;NotificationChannel downloads=new NotificationChannel(DOWNLOAD_CHANNEL,"Completed downloads",NotificationManager.IMPORTANCE_HIGH);downloads.setDescription("Your saved files");nm.createNotificationChannel(downloads);NotificationChannel updates=new NotificationChannel(UPDATE_CHANNEL,"ToolGi updates",NotificationManager.IMPORTANCE_DEFAULT);updates.setDescription("Welcome and important updates");nm.createNotificationChannel(updates);}catch(Exception e){android.util.Log.e("ToolGiNotifications","Channel creation failed",e);}}
    private void checkNotificationStartup(){if(dead||a.isFinishing()||a.isDestroyed())return;if(!a.hasWindowFocus()||!active){if(++permissionChecks<12)ui.postDelayed(()->checkNotificationStartup(),400);return;}firstLaunchPermission();}
    private void firstLaunchPermission(){if(dead||a.isFinishing()||a.isDestroyed()||!active||permissionInFlight)return;if(permissionGranted()){welcomeIfNeeded();return;}if(Build.VERSION.SDK_INT>=33&&!startupAttempted&&!prefs.getBoolean("notification_answered_v10",false)){startupAttempted=true;// Respect an actual previous denial; only recover an incomplete legacy request.
        if(prefs.getBoolean("notification_requested",false)&&picker.shouldShowRequestPermissionRationale(NOTIF_PERMISSION)){prefs.edit().putBoolean("notification_answered_v10",true).apply();return;}requestNotificationPermission();}}
    private void requestNotificationPermission(){if(Build.VERSION.SDK_INT<33||permissionGranted()||permissionInFlight)return;try{if(!picker.isAdded())throw new IllegalStateException("Permission fragment not attached");if(!declaresNotificationPermission()){toast("Notification permission missing from compiled manifest");return;}suppress();permissionInFlight=true;picker.requestPermissions(new String[]{NOTIF_PERMISSION},303);}catch(Exception e){permissionInFlight=false;android.util.Log.e("ToolGiNotifications","Permission request failed",e);toast("Open More > Notifications to enable alerts");}}
    private void notificationSettings(){suppress();if(Build.VERSION.SDK_INT>=33&&!permissionGranted()&&(!prefs.getBoolean("notification_answered_v10",false)||picker.shouldShowRequestPermissionRationale(NOTIF_PERMISSION))){requestNotificationPermission();return;}openAndroidNotificationSettings();}
    private void openAndroidNotificationSettings(){try{Intent i=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,a.getPackageName());a.startActivity(i);}catch(Exception e){toast("Open Android app notification settings");}}
    private void requestSaveNotifications(Uri u,String n,String m){if(permissionGranted())return;if(!prefs.getBoolean("notification_answered_v10",false)&&!permissionInFlight){noticeUri=u;noticeName=n;noticeMime=m;requestNotificationPermission();}}
    private void permissionResult(int req,int[] results){if(req!=303)return;permissionInFlight=false;if(results.length>0){prefs.edit().putBoolean("notification_answered_v10",true).putBoolean("notification_requested",true).apply();if(results[0]==PackageManager.PERMISSION_GRANTED){welcomeIfNeeded();if(noticeUri!=null)notifySaved(noticeUri,noticeName,noticeMime);}else toast("Notifications are off. You can enable them in More.");}noticeUri=null;noticeName=null;noticeMime=null;if(nativeScreen.equals("settings"))showSettings();else if(nativeScreen.equals("activity"))showActivity();}
    private PendingIntent openAppIntent(){Intent launch=a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());if(launch==null)launch=new Intent(a,a.getClass());launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);return PendingIntent.getActivity(a,1401,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private boolean postNotice(String channel,int id,String title,String text,PendingIntent action){if(!channelEnabled(channel)){android.util.Log.w("ToolGiNotifications","Blocked: permission or channel disabled: "+channel);return false;}try{NotificationManager nm=a.getSystemService(NotificationManager.class);Notification n=new Notification.Builder(a,channel).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(action).setAutoCancel(true).setShowWhen(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();nm.notify(id,n);return true;}catch(Exception e){android.util.Log.e("ToolGiNotifications","Notification failed",e);return false;}}
    private void welcomeIfNeeded(){if(prefs.getBoolean("welcome_notification_sent",false))return;if(postNotice(UPDATE_CHANNEL,1402,"Welcome to ToolGi!","Your everyday tools are ready. Convert, compress and calculate on your device.",openAppIntent()))prefs.edit().putBoolean("welcome_notification_sent",true).apply();}
    private void testNotification(){if(!permissionGranted()){notificationSettings();return;}if(!channelEnabled(DOWNLOAD_CHANNEL)){toast("Completed downloads channel is off");openAndroidNotificationSettings();return;}if(postNotice(DOWNLOAD_CHANNEL,1403,"ToolGi test notification","Notifications are enabled. Your completed files will appear here.",openAppIntent()))toast(downloadImportance()>=NotificationManager.IMPORTANCE_HIGH?"Test notification posted":"Test posted. Enable pop-ups in download settings.");else toast("Notification could not be posted. Check Android settings.");}
    private void notifySaved(Uri u,String n,String m){Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(u,safeMime(m)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);PendingIntent pi;try{pi=PendingIntent.getActivity(a,(int)System.nanoTime(),view,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}catch(Exception e){pi=openAppIntent();}postNotice(DOWNLOAD_CHANNEL,(int)System.nanoTime(),"Download complete",n+" — Tap to open",pi);}
    private void toast(String s){if(!dead)Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    private void suppress(){suppressUntil=SystemClock.elapsedRealtime()+120000;}
    private boolean onBack(){if(!nativeScreen.isEmpty()){resumeTools();return true;}if(web.getParent()==body){if(starter(web.getUrl()))return false;if(web.canGoBack()){web.goBack();return true;}String u=web.getUrl();if(trusted(u)&&!catalogVisible()){openCatalog();return true;}}return false;}
    private void initAds(){if(!ToolGiConfig.TEST_ADS)return;MobileAds.initialize(a,status->ui.post(()->{if(dead)return;ready=true;refreshBanner();preload();}));}
    private boolean catalogVisible(){if(home)return true;if(web.getParent()!=body||!trusted(web.getUrl()))return false;String p=Uri.parse(web.getUrl()).getPath();return p==null||p.isEmpty()||p.equals("/")||p.equals("/index.html");}
    private long nextBannerAttempt;
    private long bannerRetryMs = 60000L;
    private final Runnable bannerRetry = this::refreshBanner;

    private boolean bannerEligible(){
        return !dead && active && ready && networkReady() && catalogVisible()
            && !busy && !showingAd;
    }

    private void refreshBanner(){
        if(dead)return;
        boolean eligible=bannerEligible();
        adBox.setVisibility(eligible && bannerLoaded ? View.VISIBLE : View.GONE);
        ui.removeCallbacks(bannerRetry);
        if(banner!=null){
            if(eligible)banner.resume();else banner.pause();
            return;
        }
        if(!eligible)return;
        long wait=nextBannerAttempt-SystemClock.elapsedRealtime();
        if(wait>0){ui.postDelayed(bannerRetry,wait);return;}
        adBox.post(()->{
            if(!bannerEligible() || banner!=null)return;
            int width=(int)(root.getWidth()/a.getResources().getDisplayMetrics().density);
            if(width<=0){ui.postDelayed(bannerRetry,1000);return;}
            final AdView view=new AdView(a);
            banner=view;
            view.setAdUnitId(ToolGiConfig.BANNER);
            view.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a,width));
            view.setAdListener(new AdListener(){
                @Override public void onAdLoaded(){
                    if(dead || banner!=view)return;
                    bannerLoaded=true;
                    bannerRetryMs=60000L;
                    refreshBanner();
                }
                @Override public void onAdFailedToLoad(LoadAdError error){
                    if(dead || banner!=view)return;
                    bannerLoaded=false;
                    banner=null;
                    adBox.removeView(view);
                    view.destroy();
                    nextBannerAttempt=SystemClock.elapsedRealtime()+bannerRetryMs;
                    bannerRetryMs=Math.min(900000L,bannerRetryMs*2);
                    refreshBanner();
                }
            });
            adBox.addView(view);
            view.loadAd(new AdRequest.Builder().build());
        });
    }
    private long nextOpenAttempt;
    private void preload(){if(!active||SystemClock.elapsedRealtime()<nextOpenAttempt||!ready||dead||!networkReady()||loadingAd||openAd!=null)return;loadingAd=true;AppOpenAd.load(a,ToolGiConfig.APP_OPEN,new AdRequest.Builder().build(),new AppOpenAd.AppOpenAdLoadCallback(){@Override public void onAdLoaded(AppOpenAd ad){loadingAd=false;if(!dead){openAd=ad;loadedAt=SystemClock.elapsedRealtime();}}@Override public void onAdFailedToLoad(LoadAdError e){loadingAd=false;nextOpenAttempt=SystemClock.elapsedRealtime()+60000L;}});}
    private void maybeOpen(){long now=SystemClock.elapsedRealtime();if(!networkReady()||permissionInFlight||!catalogVisible()||busy||showingAd||now<suppressUntil||prefs.getInt("sessions",0)<4||backgroundAt==0||now-backgroundAt<60000||System.currentTimeMillis()-prefs.getLong("last_open",0)<900000)return;if(openAd==null){preload();return;}if(now-loadedAt>3*60*60*1000L){openAd=null;preload();return;}AppOpenAd ad=openAd;openAd=null;showingAd=true;refreshBanner();ad.setFullScreenContentCallback(new FullScreenContentCallback(){@Override public void onAdShowedFullScreenContent(){prefs.edit().putLong("last_open",System.currentTimeMillis()).apply();}@Override public void onAdDismissedFullScreenContent(){showingAd=false;refreshBanner();preload();}@Override public void onAdFailedToShowFullScreenContent(AdError error){showingAd=false;refreshBanner();preload();}});try{ad.show(a);}catch(Exception e){showingAd=false;refreshBanner();}}
    @Override public void onActivityResumed(Activity x){if(x!=a||dead)return;active=true;permissionChecks=0;ui.postDelayed(()->checkNotificationStartup(),650);prefs.edit().putInt("sessions",prefs.getInt("sessions",0)+1).apply();refreshBanner();maybeOpen();preload();}
    @Override public void onActivityPaused(Activity x){if(x==a){active=false;backgroundAt=SystemClock.elapsedRealtime();if(banner!=null)banner.pause();}}
    @Override public void onActivityDestroyed(Activity x){if(x!=a)return;dead=true;ui.removeCallbacks(bannerRetry);if(connectivity!=null&&networkCallback!=null)try{connectivity.unregisterNetworkCallback(networkCallback);}catch(Exception ignored){}closePort();if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}if(pendingFile!=null)pendingFile.delete();if(banner!=null)banner.destroy();if(web.getParent()==body)body.removeView(web);try{web.destroy();}catch(Exception ignored){}io.shutdown();a.getApplication().unregisterActivityLifecycleCallbacks(this);HOSTS.remove(a);}
    @Override public void onActivityCreated(Activity x,Bundle b){} @Override public void onActivityStarted(Activity x){} @Override public void onActivityStopped(Activity x){} @Override public void onActivitySaveInstanceState(Activity x,Bundle b){}
    public static final class Picker extends Fragment {ToolGiShell owner;@Override public void onActivityResult(int req,int code,Intent data){super.onActivityResult(req,code,data);if(owner!=null)owner.result(req,code,data);}@Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){super.onRequestPermissionsResult(req,permissions,results);if(owner!=null)owner.permissionResult(req,results);}}
}
