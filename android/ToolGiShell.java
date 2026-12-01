package com.allinone.pdf.image.tools.calculator;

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
    private int BG,PANEL,INK,MUTED,ACCENT,EDGE;
    private boolean day;
    private final ArrayDeque<ReturnPoint> backStack=new ArrayDeque<>();
    private boolean returning;
    private int webFloor;
    private String failedMainUrl="";
    private static final class ReturnPoint {
        final String screen,url; final int index,floor;
        ReturnPoint(String s,String u,int i,int f){screen=s;url=u;index=i;floor=f;}
    }
    private void rememberScreen(){
        if(returning)return;
        WebBackForwardList history=web.copyBackForwardList();
        String screen=!nativeScreen.isEmpty()?nativeScreen:home?"home":"web";
        backStack.push(new ReturnPoint(screen,web.getUrl(),history.getCurrentIndex(),webFloor));
        if(backStack.size()>64)backStack.removeLast();
    }
    private String appearance(){return prefs.getString("appearance","auto");}
    private String appearanceName(){String mode=appearance();return mode.equals("auto")?"Automatic":mode.equals("light")?"Day":"Night";}
    private boolean isDay(){int h=java.time.LocalTime.now().getHour();String m=appearance();return m.equals("light")||(m.equals("auto")&&h>=6&&h<18);}
    private void palette(){
        day=isDay();BG=day?0xfffffcf0:0xff17161a;PANEL=day?0xffffffff:0xff28262e;
        INK=day?0xff211e24:0xfffaf5f0;MUTED=day?0xff605866:0xffcabfcb;
        ACCENT=day?0xff59319a:0xffcfadff;EDGE=day?0xffc9bfce:0xff514858;
    }
    private void bars(){
        a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);
        a.getWindow().getDecorView().setSystemUiVisibility(day?(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR):0);
    }
    private void syncWebTheme(){
        if(!trusted(web.getUrl()))return;
        web.evaluateJavascript("if(window.ToolGiAppearance)ToolGiAppearance.set("+JSONObject.quote(appearance())+");document.documentElement.dataset.appearance='"+(day?"light":"dark")+"';",null);
    }
    private void repaint(){
        palette();bars();root.setBackgroundColor(BG);web.setBackgroundColor(BG);syncWebTheme();
        if(dnsNotice!=null){startupHost.removeView(dnsNotice);createDnsNotice();}
        if(nativeScreen.equals("settings"))showSettings();else if(nativeScreen.equals("files"))showFiles();else if(nativeScreen.equals("activity"))showActivity();
    }
    private final Runnable trackAppearance=new Runnable(){public void run(){
        if(dead||!active)return;if(day!=isDay())repaint();ui.postDelayed(this,30000);
    }};
    private void chooseAppearance(){
        String[] modes={"auto","light","dark"};
        showDialog(dialog().setTitle("Appearance").setSingleChoiceItems(new String[]{"Automatic · 6 AM to 6 PM day","Day","Night"},
            java.util.Arrays.asList(modes).indexOf(appearance()),(dialog,index)->{
                prefs.edit().putString("appearance",modes[index]).apply();dialog.dismiss();repaint();
            }).setNegativeButton("Cancel",null));
    }

    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Uri origin;
    private final boolean configured;
    private final Picker picker;
    private AdView banner;
    private boolean consentPending,consentChecked,consentAllowed,sdkStarted,bannerLoading,skipResume,interLoading,rewardLoading;
    private int bannerFailures,openFailures;
    private long bannerRetryAt,openRetryAt,interRetryAt,interLoadedAt,rewardRetryAt,rewardLoadedAt;
    private String consentStatus="Privacy check pending";
    private String bannerStatus="Not requested",openStatus="Not requested",sdkStatus="Not initialized",interStatus="Not requested",rewardStatus="Not requested";
    private long consentRetryAt,sdkRetryAt; private int consentFailures,sdkFailures,consentEpoch;
    private com.google.android.gms.ads.interstitial.InterstitialAd interAd;
    private com.google.android.gms.ads.rewarded.RewardedAd rewardAd;
    private AppOpenAd openAd;
    private long loadedAt, suppressUntil;
    private final ToolGiOpenLifecycle openLifecycle=new ToolGiOpenLifecycle();
    private long resumeEpoch; private boolean pendingForeground;
    private String openResponse="No response yet";
    private static boolean restoringConfiguration;
    private static final long RETURN_WINDOW_MS=2000L;
    private String openDecision="Waiting for first eligible reopen";
    private boolean coldPending;
    private long coldDeadline,demoUntil; private int openRequests,openLoads,openImpressions;
    private final Runnable demoAttempt=()->tryDemoOpen();
    private FrameLayout startupHost;
    private View startupCover;
    private Button startupContinue;
    private LinearLayout dnsNotice;
    private boolean dnsBlocked;
    private TextView dnsHostLabel;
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
    private android.graphics.drawable.GradientDrawable surface(int start,int end,int stroke,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{day?(start==0xff7042cb?0xffe3d0ff:PANEL):start,day?(start==0xff7042cb?0xffe3d0ff:PANEL):end});d.setCornerRadius(dp(radius));d.setStroke(dp(1),day?EDGE:stroke);return d;}
    private Button button(String title, View.OnClickListener click){Button b=new Button(a);b.setText(title);b.setTextSize(12);b.setTextColor(INK);b.setAllCaps(false);b.setMinHeight(dp(48));b.setMinimumWidth(0);b.setPadding(dp(8),dp(4),dp(8),dp(4));b.setBackground(surface(0xff37264e,0xff2b203e,0xff594771,13));b.setOnClickListener(click);return b;}
    private void addAction(LinearLayout row,String text,View.OnClickListener click){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);lp.setMargins(dp(3),dp(5),dp(3),0);row.addView(button(text,click),lp);}
    private LinearLayout card(LinearLayout host,int first,int second,int border){LinearLayout c=new LinearLayout(a);c.setOrientation(1);c.setPadding(dp(13),dp(13),dp(13),dp(13));c.setBackground(surface(first,second,border,17));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(7),0,dp(7));host.addView(c,lp);return c;}
    private TextView heading(String text,int size){TextView t=label(text,size);t.setTypeface(null,android.graphics.Typeface.BOLD);return t;}
    private TextView detail(String text){TextView t=label(text,13);t.setTextColor(MUTED);return t;}
    private String humanSize(long n){if(n<0)return "Size unavailable";return n>=1048576?String.format(Locale.US,"%.2f MB",n/1048576.0):String.format(Locale.US,"%.1f KB",n/1024.0);}
    private long fileSize(Uri u){try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getLong(0);}catch(Exception ignored){}return -1;}
    private String fileDate(long n){return n>0?new java.text.SimpleDateFormat("dd MMM yyyy · h:mm a",Locale.US).format(new Date(n)):"Saved file";}
    private String nativeType(String n){int i=n.lastIndexOf('.');return i<0?"FILE":n.substring(i+1).toUpperCase(Locale.ROOT);}
    private AlertDialog.Builder dialog(){return new AlertDialog.Builder(a,day?android.R.style.Theme_Material_Light_Dialog_Alert:android.R.style.Theme_Material_Dialog_Alert);}
    private void showDialog(AlertDialog.Builder b){AlertDialog d=b.create();d.show();if(d.getWindow()!=null)d.getWindow().setBackgroundDrawable(surface(0xff2b1a50,0xff17102e,0xff9a61e3,22));for(int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){Button x=d.getButton(which);if(x!=null)x.setTextColor(ACCENT);}}

    private ToolGiShell(Activity activity){
        a=activity; a.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); prefs=a.getSharedPreferences("toolgi_shell",0);palette();int launches=prefs.getInt("launches_v14",0);coldPending=!restoringConfiguration;restoringConfiguration=false;prefs.edit().putInt("launches_v14",Math.min(1000000,launches+1)).apply();File[] stale=a.getCacheDir().listFiles();if(stale!=null)for(File f:stale){String n=f.getName();if((n.startsWith("export-")||n.startsWith("download-"))&&n.endsWith(".tmp")&&f.lastModified()<System.currentTimeMillis()-3600000L)f.delete();}
        Uri u=Uri.parse(ToolGiConfig.TOOL_HOME); configured="https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&!u.getHost().equalsIgnoreCase("toolgi.online")&&!u.getHost().equalsIgnoreCase("www.toolgi.online")&&u.getUserInfo()==null;
        origin=configured?Uri.parse("https://"+u.getHost()+(u.getPort()==-1?"":":"+u.getPort())):null;
        root=new LinearLayout(a);root.setOrientation(1);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets k=i.getInsets(WindowInsets.Type.ime());v.setPadding(x.left,x.top,x.right,Math.max(x.bottom,k.bottom));}else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        if(a.getActionBar()!=null)a.getActionBar().hide();if(a instanceof androidx.appcompat.app.AppCompatActivity){androidx.appcompat.app.ActionBar bar=((androidx.appcompat.app.AppCompatActivity)a).getSupportActionBar();if(bar!=null)bar.hide();}a.getWindow().setStatusBarColor(BG);a.getWindow().setNavigationBarColor(BG);a.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        a.getWindow().getDecorView().setSystemUiVisibility(day?(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR):0);
        // The web UI owns its own top bar. Do not add a second native toolbar.
        header=label("ToolGi",24);
        body=new LinearLayout(a);body.setOrientation(1);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        nextToolNotice=detail("A short ad may play before your next tool.");
        nextToolNotice.setGravity(Gravity.CENTER);nextToolNotice.setPadding(dp(8),dp(4),dp(8),dp(4));
        nextToolNotice.setVisibility(View.GONE);root.addView(nextToolNotice,new LinearLayout.LayoutParams(-1,-2));
        adBox=new LinearLayout(a);adBox.setGravity(Gravity.CENTER);adBox.setVisibility(View.GONE);root.addView(adBox,new LinearLayout.LayoutParams(-1,-2));
        // Use the real Sketchware main.xml WebView rather than leaving an empty editor layout.
        View editorView=a.findViewById(R.id.webview1);
        if(editorView instanceof WebView){WebView preview=(WebView)editorView;ViewParent parent=preview.getParent();if(parent instanceof ViewGroup)((ViewGroup)parent).removeView(preview);preview.destroy();}web=new AppWebView(a);
        startupHost=new FrameLayout(a){@Override public boolean dispatchTouchEvent(android.view.MotionEvent e){if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){pendingForeground=false;}return super.dispatchTouchEvent(e);}};startupHost.addView(root,new FrameLayout.LayoutParams(-1,-1));a.setContentView(startupHost);root.requestApplyInsets();startupHost.getViewTreeObserver().addOnWindowFocusChangeListener(focused->{if(focused&&active&&!dead){initAds();maybeColdOpen();}});configureWeb();root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol)refreshBanner();});
        Picker old=(Picker)a.getFragmentManager().findFragmentByTag("toolgi_picker");picker=old==null?new Picker():old;picker.owner=this;
        if(old==null)a.getFragmentManager().beginTransaction().add(picker,"toolgi_picker").commitNow();
        a.getApplication().registerActivityLifecycleCallbacks(this);
        if(Build.VERSION.SDK_INT>=33)BackGesture.register(a,this);
        createNotificationChannels(); startNetworkMonitor();
        coldPending=coldPending&&configured&&adsConnected()&&!adFree();
        showStartupCover();
        createDnsNotice();
        if(configured)openTools();else {showHome();endCold("Local home ready");} initAds();
        root.postDelayed(()->checkNotificationStartup(),800);
    }
    private void showStartupCover(){
        LinearLayout cover=new LinearLayout(a);cover.setOrientation(1);cover.setGravity(Gravity.CENTER);cover.setPadding(dp(24),dp(20),dp(24),dp(20));cover.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{BG,BG,BG}));cover.setClickable(true);cover.setFocusable(true);
        ImageView logo=new ImageView(a);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);try{logo.setImageDrawable(a.getPackageManager().getApplicationIcon(a.getApplicationInfo()));}catch(Exception ignored){}
        cover.addView(logo,new LinearLayout.LayoutParams(dp(92),dp(92)));
        TextView brand=heading("ToolGi",34);brand.setGravity(Gravity.CENTER);LinearLayout.LayoutParams title=new LinearLayout.LayoutParams(-1,-2);title.topMargin=dp(16);cover.addView(brand,title);
        TextView tagline=detail("Your everyday toolkit");tagline.setGravity(Gravity.CENTER);cover.addView(tagline,new LinearLayout.LayoutParams(-1,-2));
        ProgressBar progress=new ProgressBar(a);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ACCENT));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(28),dp(28));pp.topMargin=dp(28);cover.addView(progress,pp);
        TextView state=detail(adsConnected()?"Getting your tools ready…":"Opening offline tools…");state.setGravity(Gravity.CENTER);LinearLayout.LayoutParams st=new LinearLayout.LayoutParams(-1,-2);st.topMargin=dp(10);cover.addView(state,st);
        startupCover=cover;startupHost.addView(cover,new FrameLayout.LayoutParams(-1,-1));coldDeadline=SystemClock.elapsedRealtime()+5500L;ui.postDelayed(()->endCold("Startup time limit"),5500L);
    }
    // A known filtering DNS hostname is a hint, not proof that an ad request was blocked.
    // Never interpret VPN, ordinary encrypted DNS, no-fill or a failed request as an ad blocker.
    private String filteringDns(){
        if(Build.VERSION.SDK_INT<28)return "";
        try{android.net.ConnectivityManager cm=a.getSystemService(android.net.ConnectivityManager.class);android.net.Network n=cm==null?null:cm.getActiveNetwork();android.net.LinkProperties lp=n==null?null:cm.getLinkProperties(n);if(lp==null||!lp.isPrivateDnsActive())return "";
            String name=lp.getPrivateDnsServerName();if(name==null)return "";String host=name.toLowerCase(Locale.ROOT).trim();while(host.endsWith("."))host=host.substring(0,host.length()-1);
            if(host.equals("dns.adguard-dns.com")||host.equals("family.adguard-dns.com")||host.equals("dns.adguard.com")||host.equals("family.adguard.com"))return host;
        }catch(Exception ignored){}return "";
    }
    private void createDnsNotice(){
        dnsNotice=new LinearLayout(a);dnsNotice.setOrientation(1);dnsNotice.setGravity(Gravity.CENTER);dnsNotice.setPadding(dp(24),dp(24),dp(24),dp(24));dnsNotice.setBackgroundColor(BG);dnsNotice.setClickable(true);dnsNotice.setFocusable(true);dnsNotice.setFocusableInTouchMode(true);dnsNotice.setVisibility(View.GONE);
        startupHost.addView(dnsNotice,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=card(dnsNotice,0xff2b203e,0xff1b1234,0xff9760dc);content.setGravity(Gravity.CENTER);content.setPadding(dp(20),dp(24),dp(20),dp(24));
        TextView title=heading("Ad-filtering DNS detected",23);title.setGravity(Gravity.CENTER);content.addView(title,new LinearLayout.LayoutParams(-1,-2));
        TextView text=detail("Ads help keep ToolGi free. To use the online tools, choose Automatic Private DNS or a non-filtering DNS provider. You do not need to disable encrypted DNS entirely.");text.setGravity(Gravity.CENTER);text.setPadding(0,dp(14),0,dp(12));content.addView(text,new LinearLayout.LayoutParams(-1,-2));
        dnsHostLabel=detail("");dnsHostLabel.setGravity(Gravity.CENTER);content.addView(dnsHostLabel,new LinearLayout.LayoutParams(-1,-2));
        content.addView(button("Open Private DNS settings",v->openNetworkSettings(false)),new LinearLayout.LayoutParams(-1,dp(52)));
        content.addView(button("Check again",v->{refreshBanner();if(dnsBlocked)toast("Filtering DNS still detected");}),new LinearLayout.LayoutParams(-1,dp(52)));

        TextView help=detail("On some phones, search for Private DNS in Android Settings. ToolGi rechecks when you return.");help.setGravity(Gravity.CENTER);help.setPadding(0,dp(12),0,0);content.addView(help);
        refreshDnsNotice();
    }
    private void refreshDnsNotice(){
        if(dnsNotice==null||dead)return;
        String dns=filteringDns();boolean blocked=!dns.isEmpty()&&!adFree();boolean changed=blocked!=dnsBlocked;dnsBlocked=blocked;
        if(blocked){dnsHostLabel.setText("Detected: "+dns);if(dnsNotice.getVisibility()!=View.VISIBLE){dnsNotice.setVisibility(View.VISIBLE);dnsNotice.bringToFront();root.setVisibility(View.INVISIBLE);dnsNotice.requestFocus();root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);root.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);web.clearFocus();android.view.inputmethod.InputMethodManager im=(android.view.inputmethod.InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE);if(im!=null)im.hideSoftInputFromWindow(web.getWindowToken(),0);}if(changed){openAd=null;interAd=null;rewardAd=null;openDecision="Known filtering DNS; online ads paused";}}
        else if(dnsNotice.getVisibility()!=View.GONE){dnsNotice.setVisibility(View.GONE);root.setVisibility(View.VISIBLE);root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);root.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);}
        if(changed&&!blocked){openRetryAt=0;bannerRetryAt=0;consentRetryAt=0;openDecision="DNS gate cleared; preloading next eligible ad";ui.post(()->{if(!dead&&active){refreshBanner();initAds();preload();checkNotificationStartup();}});}
    }
    private void openNetworkSettings(boolean vpn){suppress();String[] choices=vpn?new String[]{"android.settings.VPN_SETTINGS",android.provider.Settings.ACTION_WIRELESS_SETTINGS,android.provider.Settings.ACTION_SETTINGS}:new String[]{"android.settings.PRIVATE_DNS_SETTINGS",android.provider.Settings.ACTION_WIRELESS_SETTINGS,android.provider.Settings.ACTION_SETTINGS};for(String action:choices){try{a.startActivity(new Intent(action));return;}catch(Exception ignored){}}toast("Open Android Settings and search for Private DNS or VPN.");}
    private void dnsHelp(){String dns=filteringDns();String message=dns.isEmpty()?"No known ad-filtering Private DNS detected. Other blockers may still be active; ad unavailability can also be caused by network or advertiser demand.":"Known ad-filtering Private DNS detected: "+dns+". If you want to support ToolGi with ads, you can choose Automatic Private DNS or a non-filtering provider. Your settings remain your choice.";showDialog(dialog().setTitle("Ad connection settings").setMessage(message+"\n\nOn some phones: Settings → Network & internet / More connections → Private DNS. For VPN-based blockers, use their own settings or allowlist ToolGi.").setPositiveButton("Network settings",(d,w)->openNetworkSettings(false)).setNeutralButton("VPN settings",(d,w)->openNetworkSettings(true)).setNegativeButton("Continue",null));}
    private void clearBody(){if(web.getParent()==body){body.removeView(web);web.onPause();}body.removeAllViews();}
    private LinearLayout scrollBody(){ScrollView sc=new ScrollView(a);sc.setFillViewport(true);sc.setClipToPadding(false);LinearLayout l=new LinearLayout(a);l.setOrientation(1);l.setPadding(dp(14),dp(8),dp(14),dp(18));sc.addView(l);body.addView(sc,new LinearLayout.LayoutParams(-1,0,1));return l;}
    private LinearLayout nativePage(String title,String subtitle,String screen){if(!screen.equals(nativeScreen))rememberScreen();nativeScreen=screen;home=false;closePort();web.stopLoading();clearBody();refreshBanner();LinearLayout l=scrollBody();LinearLayout top=new LinearLayout(a);top.setGravity(Gravity.CENTER_VERTICAL);TextView mark=heading("T",25);mark.setGravity(Gravity.CENTER);mark.setBackground(surface(0xff2ca1ff,0xff9e35eb,0xffd39aff,13));top.addView(mark,new LinearLayout.LayoutParams(dp(46),dp(46)));TextView brand=heading("  ToolGi",24);top.addView(brand,new LinearLayout.LayoutParams(0,dp(48),1));top.addView(button("Back",v->onBack()));l.addView(top);LinearLayout hero=card(l,0xff2b203e,0xff201a30,0xff594771);hero.addView(heading(title,27));hero.addView(detail(subtitle));return l;}
    private final class NavIcon extends View {
        private final int kind; private final android.graphics.Paint p=new android.graphics.Paint(3);
        NavIcon(int k){super(a);kind=k;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);p.setColor(INK);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);android.graphics.Path path=new android.graphics.Path();switch(kind){case 0:path.moveTo(3,10);path.lineTo(12,3);path.lineTo(21,10);path.lineTo(21,21);path.lineTo(4,21);path.lineTo(4,10);c.drawPath(path,p);c.drawRect(9,14,15,21,p);break;case 1:for(int x:new int[]{3,14})for(int y:new int[]{3,14})c.drawRoundRect(x,y,x+7,y+7,1,1,p);break;case 2:path.moveTo(3,6);path.lineTo(10,6);path.lineTo(12,8);path.lineTo(21,8);path.lineTo(21,20);path.lineTo(3,20);path.close();c.drawPath(path,p);c.drawLine(3,11,21,11,p);break;case 3:c.drawCircle(12,12,9,p);c.drawLine(12,6,12,12,p);c.drawLine(12,12,17,15,p);break;default:c.drawCircle(12,12,7,p);c.drawCircle(12,12,2.5f,p);for(int i=0;i<8;i++){double t=i*Math.PI/4;c.drawLine(12+(float)Math.cos(t)*7,12+(float)Math.sin(t)*7,12+(float)Math.cos(t)*10,12+(float)Math.sin(t)*10,p);}break;}c.restore();}
    }
    private void navItem(LinearLayout nav,String title,int kind,boolean selected,View.OnClickListener click){LinearLayout item=new LinearLayout(a);item.setOrientation(1);item.setGravity(Gravity.CENTER);item.setPadding(dp(2),dp(5),dp(2),dp(5));item.setBackground(surface(selected?0xff7042cb:0xff211834,selected?0xff5834a4:0xff1a132b,selected?0xffa88bea:0xff322645,12));item.addView(new NavIcon(kind),new LinearLayout.LayoutParams(dp(24),dp(24)));TextView t=label(title,10);t.setGravity(Gravity.CENTER);item.addView(t,new LinearLayout.LayoutParams(-1,-2));item.setContentDescription(title);item.setFocusable(true);item.setClickable(true);item.setOnClickListener(click);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(56),1);lp.setMargins(dp(2),0,dp(2),0);nav.addView(item,lp);}
    private void nativeNav(){LinearLayout nav=new LinearLayout(a);nav.setPadding(dp(5),dp(5),dp(5),dp(6));nav.setBackgroundColor(BG);navItem(nav,"Home",0,false,v->openTools());navItem(nav,"Tools",1,false,v->openCatalog());navItem(nav,"My Files",2,nativeScreen.equals("files"),v->showFiles());navItem(nav,"Activity",3,nativeScreen.equals("activity"),v->showActivity());navItem(nav,"More",4,nativeScreen.equals("settings"),v->showSettings());body.addView(nav,new LinearLayout.LayoutParams(-1,-2));}

    private void showHome(){nativeScreen="";home=true;closePort();web.stopLoading();clearBody();header.setText("ToolGi");LinearLayout l=scrollBody();l.addView(label("Everyday tools",26));l.addView(label(configured?"Open the tool catalog or find your saved files.":"Development build · Connect the separate ToolGi app deployment to enable the tool catalog.",16));
        l.addView(button("Open tools",v->{if(configured)openTools();else toast("Tool catalog URL is not configured yet");}));
        l.addView(button("My saved files",v->showFiles()));l.addView(button("Share ToolGi",v->shareApp()));l.addView(button("Notification settings",v->notificationSettings()));
        l.addView(label("PDF • Image • Finance • Calculators • Text tools",14));refreshBanner();}
    private void showWeb(String url){
        if(!returning&&(!nativeScreen.isEmpty()||(home&&body.getChildCount()>0&&web.getParent()!=body))){
            rememberScreen();webFloor=web.copyBackForwardList().getCurrentIndex()+(url==null?0:1);
        }
        home=false;nativeScreen="";clearBody();header.setText("Tools");body.addView(web,new LinearLayout.LayoutParams(-1,-1));web.onResume();if(url!=null)web.loadUrl(url);else if(trusted(web.getUrl()))connectPort();else web.loadUrl(ToolGiConfig.TOOL_HOME);refreshBanner();}
    private String starterUrl(){return ToolGiConfig.TOOL_HOME+"offline-starter.html";}
    private boolean starter(String u){return trusted(u)&&STARTER_PATH.equals(Uri.parse(u).getPath());}
    private boolean networkReady(){try{android.net.ConnectivityManager cm=a.getSystemService(android.net.ConnectivityManager.class);android.net.Network n=cm==null?null:cm.getActiveNetwork();android.net.NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);}catch(Exception e){return false;}}
    private boolean adsConnected(){try{android.net.ConnectivityManager cm=a.getSystemService(android.net.ConnectivityManager.class);android.net.Network n=cm==null?null:cm.getActiveNetwork();android.net.NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);}catch(Exception e){return false;}}
    private void startNetworkMonitor(){try{connectivity=a.getSystemService(android.net.ConnectivityManager.class);if(connectivity==null)return;networkCallback=new android.net.ConnectivityManager.NetworkCallback(){@Override public void onAvailable(android.net.Network n){networkChanged();}@Override public void onLost(android.net.Network n){networkChanged();}@Override public void onCapabilitiesChanged(android.net.Network n,android.net.NetworkCapabilities c){networkChanged();}@Override public void onLinkPropertiesChanged(android.net.Network n,android.net.LinkProperties lp){networkChanged();}};connectivity.registerDefaultNetworkCallback(networkCallback);}catch(Exception e){networkCallback=null;}}
    private void networkChanged(){ui.post(()->{if(dead)return;if(!adsConnected()){openAd=null;adBox.setVisibility(View.GONE);endCold("No network");}refreshBanner();if(active&&adsConnected()){initAds();preload();preloadInterstitial();}});}
    private void showStarter(){endCold("Offline starter");if(dead||!configured)return;showWeb(starterUrl());}
    private void openTools(){if(!networkReady()&&!prefs.getBoolean("catalog_seen_v11",false))showStarter();else showWeb(ToolGiConfig.TOOL_HOME);}
    private void openCatalog(){if(!networkReady()&&!prefs.getBoolean("catalog_seen_v11",false))showStarter();else showWeb(ToolGiConfig.TOOL_HOME+"#view=all");}
    private void resumeTools(){
        onBack();
    }
    private boolean trusted(String url){if(!configured||url==null)return false;try{Uri x=Uri.parse(url);return "https".equalsIgnoreCase(x.getScheme())&&origin.getHost().equalsIgnoreCase(x.getHost())&&origin.getPort()==x.getPort()&&x.getUserInfo()==null;}catch(Exception e){return false;}}
    /** Disable browser context menus without consuming normal taps, scrolling or keyboard input. */
    private static final class AppWebView extends WebView {
        AppWebView(Context c){super(c);setOnLongClickListener(v->true);setLongClickable(true);setHapticFeedbackEnabled(false);setHorizontalScrollBarEnabled(false);setVerticalScrollBarEnabled(false);setOverScrollMode(View.OVER_SCROLL_NEVER);}
        @Override public android.view.ActionMode startActionMode(android.view.ActionMode.Callback callback){return null;}
        @Override public android.view.ActionMode startActionMode(android.view.ActionMode.Callback callback,int type){return null;}
    }
    private TextView nextToolNotice;
    private void updateToolNotice(){
        boolean visible=active && !showingAd && !adFree() && web.getParent()==body
            && catalogVisible() && prefs.getInt("tool_visits",0)>=prefs.getInt("inter_interval",4);
        nextToolNotice.setTextColor(MUTED);
        nextToolNotice.setBackgroundColor(BG);
        nextToolNotice.setVisibility(visible?View.VISIBLE:View.GONE);
    }
    private void configureWeb(){WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setUseWideViewPort(true);s.setLoadWithOverviewMode(false);s.setSupportZoom(false);s.setBuiltInZoomControls(false);s.setDisplayZoomControls(false);web.setBackgroundColor(BG);s.setAllowFileAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setAllowContentAccess(true);WebView.setWebContentsDebuggingEnabled(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);s.setMediaPlaybackRequiresUserGesture(true);s.setSafeBrowsingEnabled(true);android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){if(r.isForMainFrame()&&r.hasGesture()&&"mailto:devsantosh.tech@gmail.com".equals(r.getUrl().toString())){try{suppress();a.startActivity(new Intent(Intent.ACTION_SENDTO,r.getUrl()));}catch(ActivityNotFoundException e){toast("Email devsantosh.tech@gmail.com");}return true;}String target=r.getUrl().toString();
                if(!trusted(target))return true;
                if(r.isForMainFrame() && r.hasGesture() && "GET".equals(r.getMethod())
                        && !r.isRedirect() && catalogVisible() && !home && toolBannerPath(r.getUrl().getPath())){
                    if(interTransition)return true;
                    onToolTap();
                }
                // The WebView owns navigation, even if the SDK declines or fails to display.
                return false;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                Uri x=r.getUrl();String scheme=x.getScheme();
                if("GET".equals(r.getMethod())&&starter(x.toString())){java.util.Map<String,String> headers=new java.util.HashMap<>();headers.put("Cache-Control","no-store");headers.put("X-Content-Type-Options","nosniff");headers.put("Content-Security-Policy","default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src blob: data:; object-src 'none'; base-uri 'none'; form-action 'none'");return new WebResourceResponse("text/html","UTF-8",200,"OK",headers,new ByteArrayInputStream(ToolGiOffline.PAGE.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
                if(("https".equalsIgnoreCase(scheme)&&!trusted(x.toString()))||"http".equalsIgnoreCase(scheme)||"file".equalsIgnoreCase(scheme))return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
                return super.shouldInterceptRequest(v,r);
            }
            @Override public void doUpdateVisitedHistory(WebView v,String url,boolean reload){if(!dead)updateToolNotice();}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap f){closePort();refreshBanner();pageReady=false;final int epoch=++pageEpoch;if(!trusted(url)){v.stopLoading();showHome();return;}if(!starter(url)){ui.postDelayed(()->{if(!dead&&!home&&web.getParent()==body&&epoch==pageEpoch&&!pageReady&&!starter(web.getUrl())){failedMainUrl=url;web.stopLoading();showStarter();}},9000);}}
            @Override public void onPageCommitVisible(WebView v,String url){if(trusted(url)){syncWebTheme();refreshBanner();maybeColdOpen();}}
            @Override public void onPageFinished(WebView v,String url){if(trusted(url)&&!home){pageReady=true;syncWebTheme();refreshBanner();finishStartupLoad();v.evaluateJavascript("(function(){if(window.__tgNativeInteraction)return;window.__tgNativeInteraction=true;document.documentElement.classList.add('tg-native-host');const style=document.createElement('style');style.textContent='html.tg-native-host{overscroll-behavior:none;-webkit-touch-callout:none}.tg-native-host body,.tg-native-host body *{-webkit-touch-callout:none;-webkit-user-select:none;user-select:none;-webkit-tap-highlight-color:transparent}.tg-native-host input:not([type=button]):not([type=submit]):not([type=file]):not([type=range]):not([type=checkbox]):not([type=radio]),.tg-native-host textarea,.tg-native-host [contenteditable=true]{-webkit-user-select:text;user-select:text}.tg-native-host img:not([draggable=true]){-webkit-user-drag:none}';(document.head||document.documentElement).appendChild(style);document.addEventListener('contextmenu',function(e){e.preventDefault();},true);document.addEventListener('dragstart',function(e){const t=e.target;if(t&&t.closest&&t.closest('img,a')&&!t.closest('[draggable=true]'))e.preventDefault();},true);})();",null);connectPort();String path=Uri.parse(url).getPath();if("/".equals(path)||"/index.html".equals(path)){v.evaluateJavascript("Boolean(document.querySelector('#status') && document.querySelector('#listing'))",value->{if("true".equals(value))prefs.edit().putBoolean("catalog_seen_v11",true).apply();});}}refreshBanner();}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame()&&!starter(r.getUrl().toString())&&!dead){failedMainUrl=r.getUrl().toString();v.stopLoading();showStarter();}}
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse e){if(r.isForMainFrame()&&!starter(r.getUrl().toString())&&!dead){failedMainUrl=r.getUrl().toString();v.stopLoading();showStarter();}}
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){closePort();clearBody();new AlertDialog.Builder(a).setTitle("Tool engine stopped").setMessage("The document may be too large or damaged. Restart ToolGi and try a smaller file.").setPositiveButton("Restart",(d,w)->a.recreate()).setNegativeButton("Close",(d,w)->a.finish()).setOnCancelListener(d->a.finish()).show();return true;}
        });
        web.setWebChromeClient(new WebChromeClient(){@Override public boolean onJsAlert(WebView v,String url,String message,JsResult result){if(!trusted(url)){result.cancel();return true;}showDialog(dialog().setTitle("ToolGi").setMessage(message.length()>500?message.substring(0,500):message).setPositiveButton("OK",(d,w)->result.confirm()).setOnCancelListener(d->result.cancel()));return true;}
            @Override public boolean onJsConfirm(WebView v,String url,String message,JsResult result){if(!trusted(url)||dead){result.cancel();return true;}showDialog(dialog().setTitle("ToolGi").setMessage(message==null?"Continue?":message.substring(0,Math.min(500,message.length()))).setPositiveButton("Continue",(d,w)->result.confirm()).setNegativeButton("Cancel",(d,w)->result.cancel()).setOnCancelListener(d->result.cancel()));return true;}
            @Override public boolean onJsPrompt(WebView v,String url,String message,String defaultValue,JsPromptResult result){if(!trusted(url)||dead){result.cancel();return true;}EditText input=new EditText(a);input.setTextColor(INK);input.setHintTextColor(MUTED);input.setSingleLine(false);input.setPadding(dp(14),dp(8),dp(14),dp(8));input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4096)});input.setText(defaultValue==null?"":defaultValue.substring(0,Math.min(4096,defaultValue.length())));LinearLayout container=new LinearLayout(a);container.setPadding(dp(18),dp(8),dp(18),dp(8));container.addView(input,new LinearLayout.LayoutParams(-1,-2));showDialog(dialog().setTitle("ToolGi").setMessage(message==null?"Enter value":message.substring(0,Math.min(500,message.length()))).setView(container).setPositiveButton("OK",(d,w)->result.confirm(input.getText().toString())).setNegativeButton("Cancel",(d,w)->result.cancel()).setOnCancelListener(d->result.cancel()));return true;}
            @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){if(!trusted(v.getUrl())){cb.onReceiveValue(null);return true;}if(fileCallback!=null)fileCallback.onReceiveValue(null);fileCallback=cb;suppress();try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);String[] accept=p.getAcceptTypes();ArrayList<String> valid=new ArrayList<>();if(accept!=null)for(String item:accept){if(item==null)continue;for(String piece:item.split(",")){String type=piece.trim().toLowerCase(Locale.ROOT);if(type.startsWith(".")){String mapped=MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.substring(1));type=mapped==null?"":mapped;}if(type.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_*-]+")&&!valid.contains(type))valid.add(type);}}if(valid.size()==1)i.setType(valid.get(0));else if(valid.size()>1)i.putExtra(Intent.EXTRA_MIME_TYPES,valid.toArray(new String[0]));i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,p.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);picker.startActivityForResult(i,PICK);}catch(Exception e){fileCallback=null;cb.onReceiveValue(null);toast("No file picker available");}return true;}});
        web.setDownloadListener((url,ua,disposition,mime,len)->{if(!trusted(web.getUrl()))return;if(url.startsWith("blob:")||url.startsWith("data:")){web.evaluateJavascript("window.ToolGiExportURL && window.ToolGiExportURL("+JSONObject.quote(url)+","+JSONObject.quote(URLUtil.guessFileName(url,disposition,mime))+","+JSONObject.quote(mime==null?"":mime)+")",null);}else if(trusted(url)){downloadHttps(url,URLUtil.guessFileName(url,disposition,mime),mime);}else toast("External download blocked");});
    }
    private void connectPort(){closePort();if(dead||!trusted(web.getUrl()))return;WebMessagePort[] pair=web.createWebMessageChannel();port=pair[0];port.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){@Override public void onMessage(WebMessagePort p,WebMessage msg){if(p==port&&!home&&trusted(web.getUrl()))handleMessage(msg.getData());}});
        web.evaluateJavascript("(function(){if(window.__tgInstalled)return;window.__tgInstalled=true;window.addEventListener('message',function(e){if(e.data!=='toolgi-port'||!e.ports.length)return;const p=e.ports[0];if(!window.__tgClipboardInstalled){window.__tgClipboardInstalled=true;const clip=navigator.clipboard;const standard=clip&&typeof clip.writeText==='function'?clip.writeText.bind(clip):null;let lastGesture=0;document.addEventListener('click',function(ev){if(ev.isTrusted)lastGesture=Date.now();},true);document.addEventListener('keydown',function(ev){if(ev.isTrusted)lastGesture=Date.now();},true);window.__tgCopyFallback=function(value){const text=String(value);if(Date.now()-lastGesture>2000||text.length>20000)return Promise.reject(Error('Tap Copy to copy text'));return new Promise(function(resolve,reject){const id=String(Date.now())+'-'+Math.random().toString(36).slice(2);window.__tgCopyRequests=window.__tgCopyRequests||{};const timer=setTimeout(function(){delete window.__tgCopyRequests[id];reject(Error('Copy unavailable'));},4000);window.__tgCopyRequests[id]=function(ok){clearTimeout(timer);delete window.__tgCopyRequests[id];if(ok)resolve();else reject(Error('Copy unavailable'));};try{window.__tgClipboardPort.postMessage(JSON.stringify({type:'copy-text',id:id,text:text}));}catch(err){clearTimeout(timer);delete window.__tgCopyRequests[id];reject(err);}});};const write=function(value){if(!standard)return window.__tgCopyFallback(value);return standard(String(value)).catch(function(){return window.__tgCopyFallback(value);});};try{if(clip)Object.defineProperty(clip,'writeText',{value:write,configurable:true});else Object.defineProperty(navigator,'clipboard',{value:{writeText:write},configurable:true});}catch(ignored){}}window.__tgClipboardPort=p;p.onmessage=function(ev){try{const m=JSON.parse(ev.data);if(m.type==='copy-result'&&window.__tgCopyRequests&&window.__tgCopyRequests[m.id])window.__tgCopyRequests[m.id](m.ok);}catch(ignored){}};window.ToolGiNavigate=function(action){if(['files','settings','notifications','share-app','appearance'].includes(action))p.postMessage(JSON.stringify({type:'navigate',action:action}));};window.ToolGiSave=async function(blob,name){if(window.__tgExporting)throw Error('Export already running');if(!(blob instanceof Blob))throw Error('Blob required');if(blob.size>52428800)throw Error('File exceeds 50 MB');window.__tgExporting=true;try{p.postMessage(JSON.stringify({type:'start',name:name||'file',mime:blob.type||'application/octet-stream',size:blob.size}));for(let i=0;i<blob.size;i+=98304){const bytes=new Uint8Array(await blob.slice(i,i+98304).arrayBuffer());let str='';for(let j=0;j<bytes.length;j+=8192)str+=String.fromCharCode.apply(null,bytes.subarray(j,j+8192));p.postMessage(JSON.stringify({type:'chunk',data:btoa(str)}));}p.postMessage(JSON.stringify({type:'end'}));}finally{window.__tgExporting=false;}};window.ToolGiExportURL=async function(url,name,mime){try{const res=await fetch(url);let b=await res.blob();if(mime&&!b.type)b=new Blob([b],{type:mime});await window.ToolGiSave(b,name);}catch(e){alert('Could not export file');}};document.dispatchEvent(new Event('toolgi-ready'));});document.addEventListener('click',function(e){const t=e.target.closest&&e.target.closest('a[download]');if(!t||!window.ToolGiExportURL)return;if(t.href.startsWith('blob:')||t.href.startsWith('data:')){e.preventDefault();window.ToolGiExportURL(t.href,t.download,'');}},true);})();",ignored->{if(port==pair[0]&&trusted(web.getUrl()))web.postWebMessage(new WebMessage("toolgi-port",new WebMessagePort[]{pair[1]}),origin);else pair[1].close();});
    }
    private void closePort(){if(port!=null){try{port.close();}catch(Exception ignored){}port=null;} if(transfer!=null)abortTransfer();}
    private void handleMessage(String raw){if(raw==null||raw.length()>150000)return;try{JSONObject m=new JSONObject(raw);switch(m.optString("type")){
        case "copy-text": {String id=m.optString("id"),text=m.optString("text");boolean ok=false;if(active&&a.hasWindowFocus()&&id.length()<=80&&text.length()<=20000){try{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("ToolGi",text));ok=true;}}catch(Exception ignored){}}if(port!=null){JSONObject reply=new JSONObject();reply.put("type","copy-result");reply.put("id",id);reply.put("ok",ok);port.postMessage(new WebMessage(reply.toString()));}return;}
        case "navigate": if(busy||transfer!=null||!active)return;String action=m.optString("action");if(action.equals("appearance"))chooseAppearance();else if(action.equals("files"))showFiles();else if(action.equals("settings"))showSettings();else if(action.equals("notifications"))showActivity();else if(action.equals("share-app"))shareApp();return;
        case "start": if(SystemClock.elapsedRealtime()-lastExportAt<EXPORT_COOLDOWN_MS||busy||transfer!=null){toast("Finish the current export first");return;}long size=m.optLong("size",-1);if(size<0||size>ToolGiConfig.MAX_EXPORT_BYTES){toast("Unsupported export size");return;}transferName=safeName(m.optString("name"));transferMime=safeMime(m.optString("mime"));transfer=File.createTempFile("export-",".tmp",a.getCacheDir());transferOut=new BufferedOutputStream(new FileOutputStream(transfer));transferBytes=0;expectedBytes=size;lastExportAt=SystemClock.elapsedRealtime();ui.postDelayed(transferTimeout,60000);break;
        case "chunk": if(transferOut==null)return;String encoded=m.getString("data");if(encoded.length()>131072)throw new IOException("chunk too large");byte[] bytes=android.util.Base64.decode(encoded,android.util.Base64.DEFAULT);if(bytes.length==0||bytes.length>98304||transferBytes+bytes.length>expectedBytes)throw new IOException("too large");transferOut.write(bytes);transferBytes+=bytes.length;break;
        case "end": if(transferOut==null)return;if(transferBytes!=expectedBytes)throw new IOException("incomplete export");transferOut.close();File f=transfer;String n=transferName,t=transferMime;transfer=null;transferOut=null;ui.removeCallbacks(transferTimeout);confirmExport(f,n,t);break;
    }}catch(Exception e){abortTransfer();toast("Export failed");}}
    private void abortTransfer(){ui.removeCallbacks(transferTimeout);try{if(transferOut!=null)transferOut.close();}catch(Exception ignored){}if(transfer!=null)transfer.delete();transfer=null;transferOut=null;}
    private String safeName(String n){n=n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]","_").trim();if(n.isEmpty()||n.equals(".")||n.equals(".."))n="toolgi-file";return n.length()>150?n.substring(0,150):n;}
    private String safeMime(String m){return m!=null&&m.matches("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")?m:"application/octet-stream";}
    private void testExport(){if(busy)return;try{File f=File.createTempFile("export-",".tmp",a.getCacheDir());try(OutputStream out=new FileOutputStream(f)){out.write("ToolGi native file export test\n".getBytes("UTF-8"));}saveTemp(f,"toolgi-test.txt","text/plain");}catch(Exception e){toast("Unable to create test file");}}
    private void downloadHttps(String url,String name,String mime){if(busy||transfer!=null)return;busy=true;suppress();io.execute(()->{File f=null;try{f=File.createTempFile("download-",".tmp",a.getCacheDir());HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);if(c.getResponseCode()!=200)throw new IOException("HTTP");try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(f)){copy(in,out,ToolGiConfig.MAX_EXPORT_BYTES);}}finally{c.disconnect();}File done=f;ui.post(()->{busy=false;if(dead)done.delete();else confirmExport(done,safeName(name),safeMime(mime));});}catch(Exception e){if(f!=null)f.delete();ui.post(()->{busy=false;toast("Download failed");});}});}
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
    private void confirmExport(File f,String n,String m){
        if(dead||home||!active||busy||!safeExport(f,n,m)){f.delete();toast("Export blocked: invalid format or inactive tool");return;}
        final String mime=outputMime(n),proposed=meaningfulName(n),ext=proposed.substring(proposed.lastIndexOf('.'));busy=true;suppress();LinearLayout content=new LinearLayout(a);content.setOrientation(1);content.setPadding(dp(20),dp(9),dp(20),dp(9));content.addView(detail(humanSize(f.length())+" · "+nativeType(proposed)+" · Downloads/ToolGi"));EditText edit=new EditText(a);edit.setSingleLine(true);edit.setTextColor(INK);edit.setText(proposed.substring(0,proposed.length()-ext.length()));edit.setSelectAllOnFocus(false);edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});content.addView(edit,new LinearLayout.LayoutParams(-1,dp(55)));content.addView(detail("File extension: "+ext));showDialog(dialog().setTitle("Save your file").setView(content).setPositiveButton("Save",(d,w)->{busy=false;String stem=edit.getText().toString().trim();String name=stem.isEmpty()?proposed:safeName(stem+ext);saveTemp(f,name,mime);}).setNegativeButton("Cancel",(d,w)->{f.delete();busy=false;}).setOnCancelListener(d->{f.delete();busy=false;}));
    }
    private JSONArray history(){try{return new JSONArray(prefs.getString("files","[]"));}catch(Exception e){return new JSONArray();}}
    private String displayName(Uri u,String fallback){try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return fallback;}
    private void saved(Uri u,String name,String mime){busy=false;String actual=displayName(u,name);long bytes=fileSize(u);try{JSONArray old=history(),fresh=new JSONArray();JSONObject row=new JSONObject();row.put("uri",u.toString());row.put("name",actual);row.put("mime",mime);row.put("size",bytes);row.put("time",System.currentTimeMillis());fresh.put(row);for(int i=0;i<Math.min(old.length(),499);i++)fresh.put(old.getJSONObject(i));prefs.edit().putString("files",fresh.toString()).apply();}catch(Exception ignored){}if(dead)return;notifySaved(u,actual,mime);showDialog(dialog().setTitle("✓  File saved").setMessage(actual+"\n"+humanSize(bytes)+(Build.VERSION.SDK_INT>=29?"\nDownloads/ToolGi":"")).setPositiveButton("Open",(x,y)->open(u,mime)).setNeutralButton("Share",(x,y)->share(u,mime)).setNegativeButton("Done",(x,y)->requestSaveNotifications(u,actual,mime)).setOnCancelListener(x->requestSaveNotifications(u,actual,mime)));}
    private void fileCards(LinearLayout l,boolean activity){JSONArray h=history();if(h.length()==0){LinearLayout empty=card(l,0xff2b203e,0xff201a30,0xff594771);empty.addView(heading(activity?"No activity yet":"No saved files yet",19));empty.addView(detail("Your completed exports will appear here."));empty.addView(button("Explore tools",v->openTools()));return;}for(int i=0;i<h.length();i++){JSONObject r=h.optJSONObject(i);if(r==null)continue;Uri u=Uri.parse(r.optString("uri"));String n=r.optString("name"),m=r.optString("mime");if(!"content".equals(u.getScheme()))continue;String typ=nativeType(n);int tone=m.startsWith("image/")?0xff4540aa:m.equals("application/pdf")?0xff8a2358:0xff79501e;int edge=m.startsWith("image/")?0xff7c82fa:m.equals("application/pdf")?0xffef63ad:0xffffb452;LinearLayout c=card(l,tone,0xff21143e,edge);LinearLayout line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);TextView icon=heading(typ,13);icon.setGravity(Gravity.CENTER);icon.setBackground(surface(edge,tone,0xffd8b7ff,10));line.addView(icon,new LinearLayout.LayoutParams(dp(52),dp(52)));LinearLayout words=new LinearLayout(a);words.setOrientation(1);words.setPadding(dp(10),0,0,0);words.addView(heading(activity?"File saved successfully":n,15));if(activity)words.addView(detail(n));long bytes=r.optLong("size",-1);if(bytes<0)bytes=fileSize(u);words.addView(detail(humanSize(bytes)+" · "+fileDate(r.optLong("time",0))));line.addView(words,new LinearLayout.LayoutParams(0,-2,1));c.addView(line);LinearLayout actions=new LinearLayout(a);addAction(actions,"Open",v->open(u,m));addAction(actions,"Share",v->share(u,m));if(!activity){addAction(actions,"Rename",v->renameFile(u,n));addAction(actions,"Remove",v->showDialog(dialog().setTitle("Manage saved file").setMessage("Remove only from history, or delete the actual file from storage?").setPositiveButton("Delete file",(d,w)->deleteFile(u)).setNeutralButton("History only",(d,w)->{removeHistory(u);showFiles();}).setNegativeButton("Cancel",null)));}c.addView(actions);}}
    private void showFiles(){LinearLayout l=nativePage("My Files","Your downloaded files, organized and ready to use.","files");LinearLayout storage=card(l,0xff372162,0xff1b1138,0xff9761e4);storage.addView(detail("Storage location"));storage.addView(heading(Build.VERSION.SDK_INT>=29?"Downloads/ToolGi":"Chosen document location",18));storage.addView(detail(history().length()+" saved file records"));l.addView(heading("Saved downloads",20));fileCards(l,false);nativeNav();}
    private void showActivity(){LinearLayout l=nativePage("Notifications & activity","Actual file exports and device notification settings.","activity");LinearLayout c=card(l,0xff3c1b69,0xff20133b,0xffab62ec);c.addView(heading(notificationsEnabled()?"File notifications enabled":"File notifications disabled",17));c.addView(detail("Android controls permission and notification channels."));c.addView(button("Enable / manage notifications",v->notificationSettings()));c.addView(button("Download pop-up settings",v->downloadAlertSettings()));l.addView(heading("Recent activity",20));fileCards(l,true);nativeNav();}
    private LinearLayout settingsGroup(LinearLayout page,String name){
        TextView caption=heading(name,15);
        caption.setPadding(dp(4),dp(18),dp(4),0);
        page.addView(caption);
        return card(page,PANEL,PANEL,EDGE);
    }
    private void settingsRow(LinearLayout group,String name,String value,View.OnClickListener click){
        LinearLayout row=new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(52));
        row.addView(label(name,16),new LinearLayout.LayoutParams(0,-2,1));
        row.addView(detail(value.isEmpty()?"›":value+"   ›"));
        android.util.TypedValue ripple=new android.util.TypedValue();
        if(a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground,ripple,true))row.setBackgroundResource(ripple.resourceId);
        row.setFocusable(true);row.setOnClickListener(click);group.addView(row);
    }
    private void showSettings(){
        LinearLayout page=nativePage("Settings","Personalize your toolkit","settings");
        LinearLayout preferences=settingsGroup(page,"Preferences");
        settingsRow(preferences,"Appearance",appearanceName(),v->chooseAppearance());
        settingsRow(preferences,"Notifications","",v->notificationSettings());
        settingsRow(preferences,"Download alerts","",v->downloadAlertSettings());
        android.widget.Switch reminders=new android.widget.Switch(a);
        reminders.setText("Daily reminders");reminders.setTextColor(INK);reminders.setMinimumHeight(dp(52));
        reminders.setChecked(ToolGiReminders.enabled(a));preferences.addView(reminders);
        reminders.setOnCheckedChangeListener((button,checked)->{if(checked!=ToolGiReminders.enabled(a))ToolGiReminders.toggle(a);});
        LinearLayout storage=settingsGroup(page,"Files & offline");
        settingsRow(storage,"My files","",v->showFiles());
        settingsRow(storage,"Built-in offline tools","",v->showStarter());
        settingsRow(storage,"Offline packs","",v->showWeb(ToolGiConfig.TOOL_HOME+"offline.html"));
        LinearLayout info=settingsGroup(page,"Help & privacy");
        for(String[] item:new String[][]{{"Help & support","support"},{"Privacy policy","privacy"},{"Terms of use","terms"},{"About ToolGi","about"}})
            settingsRow(info,item[0],"",v->{showWeb(ToolGiConfig.TOOL_HOME+item[1]+".html");});
        if(com.google.android.ump.UserMessagingPlatform.getConsentInformation(a).getPrivacyOptionsRequirementStatus()
            ==com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED)
            settingsRow(info,"Ad privacy choices","",v->privacyOptions());
        settingsRow(info,"Share ToolGi","",v->shareApp());
        settingsRow(info,adFree()?"Ad-free until":"Watch an ad for ad-free time",adFree()?rewardEndTime():"30 min",v->rewardOffer());
        nativeNav();
    }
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
    private void createNotificationChannels(){try{NotificationManager nm=a.getSystemService(NotificationManager.class);if(nm==null)return;NotificationChannel downloads=new NotificationChannel(DOWNLOAD_CHANNEL,"Completed downloads",NotificationManager.IMPORTANCE_HIGH);downloads.setDescription("Your saved files");nm.createNotificationChannel(downloads);NotificationChannel updates=new NotificationChannel(UPDATE_CHANNEL,"ToolGi updates",NotificationManager.IMPORTANCE_DEFAULT);updates.setDescription("Welcome and important updates");updates.setShowBadge(true);downloads.enableVibration(true);downloads.setShowBadge(true);nm.createNotificationChannel(updates);}catch(Exception e){android.util.Log.e("ToolGiNotifications","Channel creation failed",e);}}
    private void checkNotificationStartup(){if(dead||a.isFinishing()||a.isDestroyed())return;if(dnsBlocked)return;if(startupCover!=null||showingAd||consentPending||!a.hasWindowFocus()||!active){if(++permissionChecks<40)ui.postDelayed(()->checkNotificationStartup(),400);return;}firstLaunchPermission();}
    private void firstLaunchPermission(){if(dead||a.isFinishing()||a.isDestroyed()||!active||permissionInFlight)return;if(startupAttempted)return;
        startupAttempted=true;
        ToolGiReminders.ensure(a);
        if(permissionGranted()){
            if(a.getSystemService(NotificationManager.class).areNotificationsEnabled())welcomeIfNeeded();
            else offerNotificationSettings();
            return;
        }
        if(!prefs.getBoolean("notification_answered_v10",false)||picker.shouldShowRequestPermissionRationale(NOTIF_PERMISSION))
            requestNotificationPermission();
        else offerNotificationSettings();
    }
    private void offerNotificationSettings(){
        showDialog(dialog().setTitle("Enable ToolGi notifications?")
            .setMessage("Get download alerts and daily tool reminders. You can manage reminders separately in More.")
            .setPositiveButton("Open settings",(d,w)->{suppress();openAndroidNotificationSettings();})
            .setNegativeButton("Later",null));
    }
    private void requestNotificationPermission(){if(Build.VERSION.SDK_INT<33||permissionGranted()||permissionInFlight)return;try{if(!picker.isAdded())throw new IllegalStateException("Permission fragment not attached");if(!declaresNotificationPermission()){toast("Notification permission missing from compiled manifest");return;}suppress();permissionInFlight=true;picker.requestPermissions(new String[]{NOTIF_PERMISSION},303);}catch(Exception e){permissionInFlight=false;android.util.Log.e("ToolGiNotifications","Permission request failed",e);toast("Open More > Notifications to enable alerts");}}
    private void notificationSettings(){suppress();if(Build.VERSION.SDK_INT>=33&&!permissionGranted()&&(!prefs.getBoolean("notification_answered_v10",false)||picker.shouldShowRequestPermissionRationale(NOTIF_PERMISSION))){requestNotificationPermission();return;}openAndroidNotificationSettings();}
    private void openAndroidNotificationSettings(){try{Intent i=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,a.getPackageName());a.startActivity(i);}catch(Exception e){toast("Open Android app notification settings");}}
    private void requestSaveNotifications(Uri u,String n,String m){if(permissionGranted())return;if(!prefs.getBoolean("notification_answered_v10",false)&&!permissionInFlight){noticeUri=u;noticeName=n;noticeMime=m;requestNotificationPermission();}}
    private void permissionResult(int req,int[] results){if(req!=303)return;permissionInFlight=false;if(results.length>0){prefs.edit().putBoolean("notification_answered_v10",true).putBoolean("notification_requested",true).apply();if(results[0]==PackageManager.PERMISSION_GRANTED){ToolGiReminders.reconcile(a);welcomeIfNeeded();if(noticeUri!=null)notifySaved(noticeUri,noticeName,noticeMime);}else toast("Notifications are off. You can enable them in More.");}noticeUri=null;noticeName=null;noticeMime=null;ui.postDelayed(()->initAds(),1000);if(nativeScreen.equals("settings"))showSettings();else if(nativeScreen.equals("activity"))showActivity();}
    private PendingIntent openAppIntent(){Intent launch=a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());if(launch==null)launch=new Intent(a,a.getClass());launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);return PendingIntent.getActivity(a,1401,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    private boolean postNotice(String channel,int id,String title,String text,PendingIntent action){if(!channelEnabled(channel)){android.util.Log.w("ToolGiNotifications","Blocked: permission or channel disabled: "+channel);return false;}try{NotificationManager nm=a.getSystemService(NotificationManager.class);Notification n=new Notification.Builder(a,channel).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(action).setAutoCancel(true).setShowWhen(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();nm.notify(id,n);return true;}catch(Exception e){android.util.Log.e("ToolGiNotifications","Notification failed",e);return false;}}
    private void welcomeIfNeeded(){if(prefs.getBoolean("welcome_notification_sent",false))return;if(postNotice(UPDATE_CHANNEL,1402,"Welcome to ToolGi!","Your everyday tools are ready. Convert, compress and calculate on your device.",openAppIntent()))prefs.edit().putBoolean("welcome_notification_sent",true).apply();}
    private void testNotification(){if(!permissionGranted()){notificationSettings();return;}if(!channelEnabled(DOWNLOAD_CHANNEL)){toast("Completed downloads channel is off");openAndroidNotificationSettings();return;}if(postNotice(DOWNLOAD_CHANNEL,1403,"ToolGi test notification","Notifications are enabled. Your completed files will appear here.",openAppIntent()))toast(downloadImportance()>=NotificationManager.IMPORTANCE_HIGH?"Test notification posted":"Test posted. Enable pop-ups in download settings.");else toast("Notification could not be posted. Check Android settings.");}
    private void notifySaved(Uri u,String n,String m){Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(u,safeMime(m)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);PendingIntent pi;try{pi=PendingIntent.getActivity(a,(int)System.nanoTime(),view,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}catch(Exception e){pi=openAppIntent();}postNotice(DOWNLOAD_CHANNEL,(int)System.nanoTime(),"Download complete",n+" · "+humanSize(fileSize(u))+" — Tap to open",pi);}
    private void toast(String s){if(!dead)Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    private void suppress(){skipResume=true;pendingForeground=false;suppressUntil=SystemClock.elapsedRealtime()+5000L;}
    @android.annotation.TargetApi(33)
    private static final class BackGesture {
        static void register(Activity a,ToolGiShell shell){
            a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->shell.onBack());
        }
    }
    private void confirmExit(){
        showDialog(dialog().setTitle("Leave ToolGi?").setMessage("Your saved files will stay on this device.")
            .setNegativeButton("Stay",null).setPositiveButton("Leave",(d,w)->a.moveTaskToBack(true)));
    }
    private boolean onBack(){
        if(dnsBlocked){confirmExit();return true;}
        if(startupCover!=null){endCold("Startup dismissed");return true;}
        if(nativeScreen.isEmpty()&&!home&&web.getParent()==body){
            WebBackForwardList history=web.copyBackForwardList();
            int current=history.getCurrentIndex();
            for(int i=current-1;i>=Math.max(0,webFloor);i--){
                String previous=history.getItemAtIndex(i).getUrl();
                if(trusted(previous)&&!previous.equals(web.getUrl())&&!previous.equals(failedMainUrl)){
                    web.goBackOrForward(i-current);return true;
                }
            }
        }
        if(!backStack.isEmpty()){
            ReturnPoint previous=backStack.pop();returning=true;webFloor=previous.floor;
            try{
                switch(previous.screen){
                case "settings":showSettings();break;
                case "files":showFiles();break;
                case "activity":showActivity();break;
                case "web":
                    if(!trusted(previous.url)){showHome();break;}
                    WebBackForwardList history=web.copyBackForwardList();
                    if(previous.index>=0&&previous.index<history.getSize()&&previous.url.equals(history.getItemAtIndex(previous.index).getUrl())){
                        showWeb(null);int offset=previous.index-history.getCurrentIndex();
                        if(offset!=0)web.goBackOrForward(offset);
                    }else showWeb(previous.url);
                    break;
                default:showHome();
                }
            }finally{returning=false;}
        }else if(!home&&!catalogVisible()){showHome();}
        else confirmExit();
        return true;
    }
    // Only the SDK determines fill; never retry in a tight loop or force a late full-screen ad.
    private boolean adAllowed(){return !dead&&ready&&consentAllowed&&!adFree()&&!dnsBlocked&&adsConnected();}
    private String rewardEndTime(){return android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date(prefs.getLong("ad_free_until",0)));}
    private final Runnable rewardExpiry=this::restoreAds;
    private void restoreAds(){
        ui.removeCallbacks(rewardExpiry);if(dead)return;
        long remaining=prefs.getLong("ad_free_until",0)-System.currentTimeMillis();
        if(remaining>0){ui.postDelayed(rewardExpiry,remaining);return;}
        if(prefs.contains("ad_free_until")){
            prefs.edit().remove("ad_free_until").apply();
            if(active){initAds();refreshBanner();preload();preloadInterstitial();if(nativeScreen.equals("settings"))showSettings();}
        }
    }
    private boolean adFree(){return System.currentTimeMillis()<prefs.getLong("ad_free_until",0);}
    private AdRequest request(){return new AdRequest.Builder().build();}
    private long retryDelay(int failures){return Math.min(300000L,30000L*(1L<<Math.min(4,Math.max(0,failures-1))));}
    private void initAds(){
        if(dead||!active||dnsBlocked||!adsConnected()||consentPending||permissionInFlight)return;
        
        if(consentChecked&&consentAllowed){startAdsSdk();return;}
        if(SystemClock.elapsedRealtime()<consentRetryAt)return;
        consentPending=true;consentStatus="Checking privacy eligibility";final int epoch=++consentEpoch;
        ToolGiConsent.update(a,ToolGiConfig.TEST_ADS,(allowed,status)->ui.post(()->{
            if(dead||epoch!=consentEpoch)return;consentPending=false;consentChecked=allowed;consentAllowed=allowed;consentStatus=status;
            if(!allowed){openAd=null;interAd=null;rewardAd=null;discardBanner();endCold("Privacy unavailable: "+status);refreshBanner();long delay=retryDelay(++consentFailures);consentRetryAt=SystemClock.elapsedRealtime()+delay;ui.postDelayed(()->initAds(),delay);return;}
            consentFailures=0;consentRetryAt=0;startAdsSdk();maybeColdOpen();
        }));
        if(ToolGiConsent.canRequest(a)){
            consentAllowed=true;
            startAdsSdk();
        }
    }
    private void startAdsSdk(){if(dead||!consentAllowed)return;if(ready){preload();refreshBanner();preloadInterstitial();return;}
        if(sdkStarted||SystemClock.elapsedRealtime()<sdkRetryAt)return;sdkStarted=true;sdkStatus="Initializing";
        try{MobileAds.initialize(a,status->ui.post(()->{if(dead)return;ready=true;sdkFailures=0;sdkStatus="Initialized (Google Mobile Ads "+MobileAds.getVersion()+")";preload();refreshBanner();preloadInterstitial();maybeColdOpen();}));}
        catch(Exception|LinkageError e){sdkStarted=false;ready=false;sdkStatus="Initialization error: "+e.getClass().getSimpleName();long delay=retryDelay(++sdkFailures);sdkRetryAt=SystemClock.elapsedRealtime()+delay;ui.postDelayed(()->initAds(),delay);}
    }
    private String adError(AdError e){return e.getDomain()+" / "+e.getCode()+": "+e.getMessage();}
    private String sdkVersion(){try{return String.valueOf(MobileAds.class.getMethod("getVersion").invoke(null));}catch(Exception|LinkageError e){return "Unknown";}}
    private String openBlock(){if(dead||a.isFinishing()||a.isDestroyed())return "Activity not available";if(!active)return "Not in foreground";if(dnsBlocked)return "Filtering DNS gate";if(!adsConnected())return "No network";if(adFree())return "Ad-free reward active";if(!consentAllowed)return "Privacy: "+consentStatus;if(!ready)return "SDK: "+sdkStatus;if(showingAd)return "Fullscreen already showing";if(busy||transfer!=null||fileCallback!=null)return "File task in progress";if(permissionInFlight||consentPending)return "Permission/privacy dialog active";if(SystemClock.elapsedRealtime()<suppressUntil)return "External action cooldown";if(!a.hasWindowFocus())return "No window focus";return "Eligible";}
    private void openInspector(){if(!ToolGiConfig.TEST_ADS)return;if(!ready){toast("Ad SDK not ready: "+sdkStatus);return;}suppress();try{Class<?> listener=Class.forName("com.google.android.gms.ads.OnAdInspectorClosedListener");Object cb=java.lang.reflect.Proxy.newProxyInstance(listener.getClassLoader(),new Class<?>[]{listener},(p,m,args)->{if(m.getDeclaringClass()==Object.class){if(m.getName().equals("hashCode"))return System.identityHashCode(p);if(m.getName().equals("equals"))return p==args[0];return "ToolGiInspector";}if(args!=null&&args.length>0&&args[0]!=null)ui.post(()->toast(String.valueOf(args[0])));return null;});MobileAds.class.getMethod("openAdInspector",Context.class,listener).invoke(null,a,cb);}catch(Exception|LinkageError e){toast("Ad Inspector unavailable in installed SDK: "+e.getClass().getSimpleName());}}

    private void adDiagnostics(){String appId="Missing";try{android.content.pm.ApplicationInfo i=a.getPackageManager().getApplicationInfo(a.getPackageName(),PackageManager.GET_META_DATA);if(i.metaData!=null)appId=String.valueOf(i.metaData.getString("com.google.android.gms.ads.APPLICATION_ID"));}catch(Exception ignored){}
        String ump;try{Class.forName("com.google.android.ump.UserMessagingPlatform");Class.forName("com.google.android.ump.ConsentInformation").getMethod("canRequestAds");ump="Available";}catch(Exception|LinkageError e){ump="Missing or outdated (needs UMP 2.1+ compatible with Ads SDK)";}
        String report="Build: "+(ToolGiConfig.TEST_ADS?"DEMO":"LIVE")+"\nPackage: "+a.getPackageName()+"\nApp ID: "+appId+"\nNetwork connected: "+adsConnected()+"\nInternet validated: "+networkReady()+"\nKnown filtering Private DNS: "+(!filteringDns().isEmpty())+"\nDNS gate: "+dnsBlocked+"\nApp Open unit: "+ToolGiConfig.APP_OPEN+"\nUMP: "+ump+"\nPrivacy: "+consentStatus+"\nSDK: "+sdkStatus+" ("+sdkVersion()+")"+"\nAd-free active: "+adFree()+"\nBanner screen eligible: "+bannerScreen()+"\nBanner: "+bannerStatus+"\nBanner requests / impressions: "+bannerRequests+" / "+bannerImpressions+"\nBanner response: "+bannerResponse+"\nApp Open: "+openStatus+"\nOpen decision: "+openDecision+"\nCurrent eligibility: "+openBlock()+"\nLast response: "+openResponse+"\nRequests / loaded / impressions: "+openRequests+" / "+openLoads+" / "+openImpressions+"\nAd cached: "+(openAd!=null)+"\nAd age seconds: "+(openAd==null?0:(SystemClock.elapsedRealtime()-loadedAt)/1000)+"\nWindow focus: "+a.hasWindowFocus()+"\nFullscreen guard: "+showingAd+" / task busy: "+busy+"\nForeground sessions: "+prefs.getInt("launches_v14",0)+"\nReturn window: "+(RETURN_WINDOW_MS/1000)+" sec\nInterstitial: "+interStatus+"\nReward: "+rewardStatus;
        showDialog(dialog().setTitle("Ad diagnostics").setMessage(report).setPositiveButton("Close",null).setNeutralButton("Copy report",(d,w)->{android.content.ClipboardManager cm=(android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);if(cm!=null)cm.setPrimaryClip(ClipData.newPlainText("ToolGi Ads",report));}).setNegativeButton("Retry privacy",(d,w)->{if(!consentAllowed&&!consentPending){consentRetryAt=0;initAds();}else{resumeTools();initAds();}}));
    }
    private boolean catalogVisible(){if(home)return true;if(web.getParent()!=body||!trusted(web.getUrl()))return false;String p=Uri.parse(web.getUrl()).getPath();return p==null||p.isEmpty()||p.equals("/")||p.equals("/index.html");}
    private boolean bannerScreen(){
        if(catalogVisible())return true;
        if(web.getParent()!=body||!trusted(web.getUrl()))return false;
        String path=Uri.parse(web.getUrl()).getPath();
        return toolBannerPath(path);
    }
    static boolean toolBannerPath(String path){
        return path!=null&&(path.startsWith("/tools/")||path.equals("/compressor.html")
            ||path.equals("/resizer.html")||path.equals("/interest.html"));
    }
    private boolean bannerEligible(){return startupCover==null&&active&&adAllowed()&&bannerScreen()&&!busy&&!showingAd&&!permissionInFlight&&!consentPending;}
    private int bannerWidth, bannerRequests, bannerImpressions;
    private String bannerResponse="None";
    private final Runnable retryBanner=this::refreshBanner;
    private void discardBanner(){
        AdView old=banner;
        banner=null;bannerLoaded=false;bannerLoading=false;
        if(old!=null){adBox.removeView(old);old.destroy();}
        adBox.setVisibility(View.GONE);
    }
    private void retryBannerLater(String why){
        bannerStatus=why;
        discardBanner();
        long wait=retryDelay(++bannerFailures);
        bannerRetryAt=SystemClock.elapsedRealtime()+wait;
        ui.removeCallbacks(retryBanner);
        ui.postDelayed(retryBanner,wait);
    }
    private void refreshBanner(){
        if(dead)return;
        updateToolNotice();
        refreshDnsNotice();
        boolean eligible=bannerEligible();
        adBox.setVisibility(eligible && bannerLoaded ? View.VISIBLE : View.GONE);
        if(!eligible){if(banner!=null)banner.pause();return;}
        int px=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
        int width=(int)(px/a.getResources().getDisplayMetrics().density);
        if(width<=0)return; // Root layout listener will retry once measured.
        if(banner!=null && width!=bannerWidth)discardBanner();
        if(banner!=null){banner.resume();return;}
        if(SystemClock.elapsedRealtime()<bannerRetryAt)return;
        final AdView view=new AdView(a);
        banner=view;bannerWidth=width;bannerLoading=true;
        try{
            view.setAdUnitId(ToolGiConfig.BANNER);
            view.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a,width));
            view.setAdListener(new AdListener(){
                @Override public void onAdLoaded(){
                    if(dead||banner!=view)return;
                    bannerLoading=false;bannerLoaded=true;bannerFailures=0;bannerRetryAt=0;
                    bannerStatus="Loaded";bannerResponse=view.getResponseInfo()==null?"None":String.valueOf(view.getResponseInfo().getResponseId());
                    refreshBanner();
                }
                @Override public void onAdImpression(){if(!dead && banner==view)bannerImpressions++;}
                @Override public void onAdFailedToLoad(LoadAdError error){
                    if(dead||banner!=view)return;
                    bannerResponse=error.getResponseInfo()==null?"None":String.valueOf(error.getResponseInfo().getResponseId());
                    retryBannerLater(adError(error));
                }
            });
            adBox.addView(view,new LinearLayout.LayoutParams(-2,-2));
            bannerRequests++;bannerStatus="Requesting";view.loadAd(request());
        }catch(RuntimeException|LinkageError e){retryBannerLater("Banner setup: "+e);}
    }
    private void preload(){if(!active||!adAllowed()||loadingAd||showingAd)return;long now=SystemClock.elapsedRealtime();if(openAd!=null&&!ToolGiOpenLifecycle.fresh(now,loadedAt))openAd=null;if(openAd!=null||now<openRetryAt)return;loadingAd=true;openRequests++;openStatus="Requesting";android.util.Log.d("ToolGiAds","App Open request "+openRequests);try{AppOpenAd.load(a,ToolGiConfig.APP_OPEN,request(),new AppOpenAd.AppOpenAdLoadCallback(){@Override public void onAdLoaded(AppOpenAd ad){loadingAd=false;openFailures=0;openLoads++;openStatus="Loaded";try{openResponse=String.valueOf(ad.getResponseInfo().getResponseId());}catch(Exception|LinkageError ignored){}if(adAllowed()){openAd=ad;loadedAt=SystemClock.elapsedRealtime();maybeColdOpen();tryDemoOpen();}}@Override public void onAdFailedToLoad(LoadAdError e){loadingAd=false;if(dead)return;openStatus=adError(e);try{openResponse=e.getResponseInfo()==null?"No response ID":String.valueOf(e.getResponseInfo().getResponseId());}catch(Exception|LinkageError ignored){}demoUntil=0;android.util.Log.w("ToolGiAds",openStatus);endCold("App Open load failed");long delay=retryDelay(++openFailures);openRetryAt=SystemClock.elapsedRealtime()+delay;ui.postDelayed(()->preload(),delay);}});}catch(Exception|LinkageError e){loadingAd=false;openStatus="Request exception: "+e.getClass().getSimpleName();endCold("App Open request failed");long delay=retryDelay(++openFailures);openRetryAt=now+delay;ui.postDelayed(()->preload(),delay);}}
    private boolean fullscreenEligible(){return active&&adAllowed()&&!showingAd&&!busy&&!permissionInFlight&&!consentPending&&fileCallback==null&&transfer==null&&!a.isFinishing()&&!a.isDestroyed()&&SystemClock.elapsedRealtime()>=suppressUntil;}
    private boolean cooldown(long millis){long last=prefs.getLong("last_fullscreen",0),now=System.currentTimeMillis();return last==0||now<last||now-last>=millis;}
    private FullScreenContentCallback fullscreenCallback(){return new FullScreenContentCallback(){@Override public void onAdShowedFullScreenContent(){prefs.edit().putLong("last_fullscreen",System.currentTimeMillis()).apply();}@Override public void onAdDismissedFullScreenContent(){finishFullscreen();}@Override public void onAdFailedToShowFullScreenContent(AdError error){finishFullscreen();}};}
    private void finishFullscreen(){showingAd=false;skipResume=!active;refreshBanner();preload();preloadInterstitial();}
    private void endCold(String why){if(!coldPending&&startupCover==null)return;coldPending=false;if(startupCover!=null){startupHost.removeView(startupCover);startupCover=null;}openDecision=why;refreshDnsNotice();ui.post(()->refreshBanner());}
    private void finishStartupLoad(){
        if(startupCover==null)return;
        maybeColdOpen();
        if(startupCover==null||showingAd)return;
        if(!coldPending){endCold("Tools ready");return;}
        // Let the user enter immediately while a launch request finishes.
        if(startupContinue==null){
            startupContinue=button("Continue to tools",v->endCold("User entered tools"));
            ((LinearLayout)startupCover).addView(startupContinue);
        }
    }
    private void maybeColdOpen(){if(!coldPending||startupCover==null||!pageReady)return;
        if(SystemClock.elapsedRealtime()>=coldDeadline){endCold("Startup time limit");return;}
        if(!fullscreenEligible()||!a.hasWindowFocus()||openAd==null)return;
        // Cover still owns the screen, even if the underlying web catalog finished loading.
        showOpen(false);if(!showingAd&&startupCover!=null)endCold("Cold ad could not show");
    }
    private void maybeOpen(){long now=SystemClock.elapsedRealtime();
        if(!fullscreenEligible()){openDecision=openBlock();return;}
        if(!a.hasWindowFocus()){openDecision="Waiting for foreground window";return;}
        if(openAd==null||now-loadedAt>=14400000L){openAd=null;openDecision="Not ready on resume; preloading next ad";preload();return;}
        openDecision="Eligible reopen";showOpen(false);
    }
    private void showOpen(boolean manualDemo){
        if(!fullscreenEligible()||!a.hasWindowFocus()||openAd==null)return;
        if(SystemClock.elapsedRealtime()-loadedAt>=14400000L){openAd=null;openStatus="Expired";preload();return;}
        AppOpenAd ad=openAd;openAd=null;showingAd=true;openStatus="Showing";refreshBanner();
        ad.setFullScreenContentCallback(new FullScreenContentCallback(){
            @Override public void onAdShowedFullScreenContent(){openStatus="Shown";endCold("Cold launch ad shown");android.util.Log.d("ToolGiAds","App Open shown");prefs.edit().putLong("last_fullscreen",System.currentTimeMillis()).apply();}
            @Override public void onAdImpression(){openImpressions++;android.util.Log.d("ToolGiAds","App Open impression");}
            @Override public void onAdClicked(){suppress();}
            @Override public void onAdDismissedFullScreenContent(){openStatus="Dismissed; preloading next";endCold("Ad dismissed");finishFullscreen();}
            @Override public void onAdFailedToShowFullScreenContent(AdError e){openStatus="Show failed: "+adError(e);endCold("Ad show failed");finishFullscreen();}
        });
        try{ad.show(a);}catch(Exception|LinkageError e){openStatus="Show exception: "+e.getClass().getSimpleName();endCold("Ad show exception");finishFullscreen();}
    }
    private void testAppOpen(){if(!ToolGiConfig.TEST_ADS)return;
        if(showingAd||busy||permissionInFlight||!adsConnected()){toast("Demo unavailable: check Ad diagnostics");return;}
        demoUntil=SystemClock.elapsedRealtime()+20000L;openRetryAt=0;if(fileCallback==null&&transfer==null&&!consentPending)suppressUntil=0;initAds();preload();tryDemoOpen();
        if(demoUntil!=0)toast("Requesting demo App Open ad…");
    }
    private void tryDemoOpen(){ui.removeCallbacks(demoAttempt);if(!ToolGiConfig.TEST_ADS||demoUntil==0)return;
        if(dead||!active||!"settings".equals(nativeScreen)||SystemClock.elapsedRealtime()>=demoUntil){demoUntil=0;return;}
        if(fullscreenEligible()&&a.hasWindowFocus()&&openAd!=null){demoUntil=0;openDecision="Explicit demo-only App Open test";showOpen(true);return;}
        ui.postDelayed(demoAttempt,350);
    }
    private boolean interTransition;
    private final Runnable retryInterstitial=this::preloadInterstitial;

    private int nextInterval(){return java.util.concurrent.ThreadLocalRandom.current().nextInt(3,5);}
    private int interInterval(){
        int threshold=prefs.getInt("inter_interval",0);
        if(threshold!=3&&threshold!=4){
            threshold=nextInterval();
            prefs.edit().putInt("inter_interval",threshold).apply();
        }
        return threshold;
    }
    private void preloadInterstitial(){
        if(!active||!adAllowed()||showingAd||interLoading)return;
        long now=SystemClock.elapsedRealtime();
        if(interAd!=null && now-interLoadedAt>=3600000L)interAd=null;
        if(interAd!=null||now<interRetryAt)return;
        interLoading=true;
        try{
            com.google.android.gms.ads.interstitial.InterstitialAd.load(a,ToolGiConfig.INTERSTITIAL,request(),
                new com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback(){
                    @Override public void onAdLoaded(com.google.android.gms.ads.interstitial.InterstitialAd ad){
                        interLoading=false;
                        if(adAllowed()){interAd=ad;interLoadedAt=SystemClock.elapsedRealtime();interStatus="Loaded";}
                    }
                    @Override public void onAdFailedToLoad(LoadAdError error){retryInterstitial(adError(error));}
                });
        }catch(RuntimeException|LinkageError e){retryInterstitial("Request unavailable");}
    }
    private void retryInterstitial(String reason){
        interLoading=false;interStatus=reason;
        if(dead)return;
        interRetryAt=SystemClock.elapsedRealtime()+60000L;
        ui.removeCallbacks(retryInterstitial);ui.postDelayed(retryInterstitial,60000L);
    }
    private void onToolTap(){
        if(adFree())return;
        int threshold=interInterval();
        int clicks=prefs.getInt("tool_visits",0);
        if(clicks<threshold){
            prefs.edit().putInt("tool_visits",clicks+1).apply();
            preloadInterstitial();return;
        }
        if(!fullscreenEligible()||!a.hasWindowFocus()||startupCover!=null)return;
        if(interAd==null||SystemClock.elapsedRealtime()-interLoadedAt>=3600000L){
            interAd=null;preloadInterstitial();return;
        }
        com.google.android.gms.ads.interstitial.InterstitialAd ad=interAd;
        interAd=null;interTransition=true;showingAd=true;refreshBanner();
        ad.setFullScreenContentCallback(new FullScreenContentCallback(){
            @Override public void onAdShowedFullScreenContent(){
                prefs.edit().putInt("tool_visits",0).putInt("inter_interval",nextInterval())
                    .putLong("last_fullscreen",System.currentTimeMillis()).apply();
            }
            @Override public void onAdDismissedFullScreenContent(){endInterstitial();}
            @Override public void onAdFailedToShowFullScreenContent(AdError e){endInterstitial();}
        });
        try{ad.show(a);}catch(RuntimeException|LinkageError e){endInterstitial();}
    }
    private void endInterstitial(){
        if(!interTransition)return;
        interTransition=false;finishFullscreen();
    }
    private void rewardOffer(){if(adFree()){toast("All ads are paused until "+rewardEndTime());return;}if(!adAllowed()||!active||showingAd||consentPending||permissionInFlight||busy){toast("Rewarded ad unavailable. All tools still work.");return;}if(rewardAd==null||SystemClock.elapsedRealtime()-rewardLoadedAt>=3600000L){rewardAd=null;if(rewardLoading){toast("Loading reward. Try again in a moment.");return;}if(SystemClock.elapsedRealtime()<rewardRetryAt){toast("No reward ad right now. Try again later.");return;}rewardLoading=true;rewardStatus="Requesting";toast("Loading the optional ad…");try{com.google.android.gms.ads.rewarded.RewardedAd.load(a,ToolGiConfig.REWARD,request(),new com.google.android.gms.ads.rewarded.RewardedAdLoadCallback(){@Override public void onAdLoaded(com.google.android.gms.ads.rewarded.RewardedAd ad){rewardLoading=false;rewardStatus="Loaded";if(adAllowed()){rewardAd=ad;rewardLoadedAt=SystemClock.elapsedRealtime();if(active&&!dead&&!showingAd&&nativeScreen.equals("settings")&&a.hasWindowFocus())rewardOffer();}}@Override public void onAdFailedToLoad(LoadAdError e){rewardLoading=false;rewardStatus=adError(e);rewardRetryAt=SystemClock.elapsedRealtime()+60000;toast("No reward ad available right now.");}});}catch(Exception e){rewardLoading=false;rewardRetryAt=SystemClock.elapsedRealtime()+60000;}return;}showDialog(dialog().setTitle("Optional reward").setMessage("Watch one ad to unlock 30 minutes without banner or full-screen ads. All tools remain free if you skip.").setPositiveButton("Watch ad",(d,w)->showReward()).setNegativeButton("Skip",null));}
    private void showReward(){if(!adAllowed()||!active||showingAd||busy||permissionInFlight||rewardAd==null||SystemClock.elapsedRealtime()-rewardLoadedAt>=3600000L)return;com.google.android.gms.ads.rewarded.RewardedAd ad=rewardAd;rewardAd=null;showingAd=true;refreshBanner();ad.setFullScreenContentCallback(fullscreenCallback());try{ad.show(a,reward->{prefs.edit().putLong("ad_free_until",System.currentTimeMillis()+1800000L).putInt("tool_visits",0).apply();if(dead)return;openAd=null;interAd=null;discardBanner();restoreAds();if(nativeScreen.equals("settings"))showSettings();toast("All ads paused until "+rewardEndTime());});}catch(Exception e){finishFullscreen();}}
    private void privacyOptions(){suppress();if(consentPending){toast("Privacy choices are loading");return;}consentPending=true;consentAllowed=false;openAd=null;interAd=null;rewardAd=null;if(banner!=null){banner.destroy();banner=null;bannerLoaded=false;bannerLoading=false;adBox.removeAllViews();}refreshBanner();ToolGiConsent.options(a,ToolGiConfig.TEST_ADS,(allowed,status)->ui.post(()->{if(dead)return;consentPending=false;consentAllowed=allowed;consentChecked=allowed;consentStatus=status;if(allowed)startAdsSdk();else{consentRetryAt=SystemClock.elapsedRealtime()+60000;ui.postDelayed(()->initAds(),60000);}refreshBanner();preload();toast("Privacy options closed.");}));}
    @Override public void onActivityResumed(Activity x){
        if(x!=a||dead)return;
        active=true;restoreAds();ui.removeCallbacks(trackAppearance);trackAppearance.run();ToolGiReminders.ensure(a);final long epoch=++resumeEpoch;refreshDnsNotice();ui.postDelayed(()->refreshDnsNotice(),800);
        boolean skip=skipResume;skipResume=false;long away=openLifecycle.resumed(SystemClock.elapsedRealtime(),skip,0L);
        pendingForeground=away>=0&&!dnsBlocked&&!showingAd&&startupCover==null;
        if(away>=0)startupAttempted=false;
        if(pendingForeground){
            prefs.edit().putInt("launches_v14",Math.min(1000000,prefs.getInt("launches_v14",0)+1)).apply();
            {final long deadline=SystemClock.elapsedRealtime()+RETURN_WINDOW_MS;final Runnable attempt=new Runnable(){public void run(){
                if(dead||!active||epoch!=resumeEpoch||!pendingForeground)return;
                if(openAd!=null && ToolGiOpenLifecycle.fresh(SystemClock.elapsedRealtime(),loadedAt) && fullscreenEligible() && a.hasWindowFocus()){pendingForeground=false;maybeOpen();}
                else if(SystemClock.elapsedRealtime()<deadline)ui.postDelayed(this,75);
                else {pendingForeground=false;openDecision="Foreground window ended; cache for next return";}
            }};ui.post(attempt);}
        }else if(skip)openDecision="External handoff skipped";
        refreshBanner();initAds();preload();preloadInterstitial();
        if(coldPending)ui.postDelayed(()->maybeColdOpen(),150);ui.postDelayed(()->{if(active&&!dead)initAds();},700);
        permissionChecks=0;ui.postDelayed(()->checkNotificationStartup(),850);
    }
    @Override public void onActivityPaused(Activity x){if(x!=a)return;active=false;pendingForeground=false;++resumeEpoch;if(skipResume&&SystemClock.elapsedRealtime()>=suppressUntil&&!permissionInFlight&&fileCallback==null&&!showingAd)skipResume=false;demoUntil=0;ui.removeCallbacks(demoAttempt);if(banner!=null)banner.pause();if(startupCover!=null&&!showingAd)endCold("Startup interrupted");}
    @Override public void onActivityDestroyed(Activity x){if(x!=a)return;restoringConfiguration=x.isChangingConfigurations();dead=true;ui.removeCallbacks(retryInterstitial);ui.removeCallbacks(rewardExpiry);ui.removeCallbacks(retryBanner);if(connectivity!=null&&networkCallback!=null)try{connectivity.unregisterNetworkCallback(networkCallback);}catch(Exception ignored){}closePort();if(fileCallback!=null){fileCallback.onReceiveValue(null);fileCallback=null;}if(pendingFile!=null)pendingFile.delete();if(banner!=null)banner.destroy();if(web.getParent()==body)body.removeView(web);try{web.destroy();}catch(Exception ignored){}io.shutdown();a.getApplication().unregisterActivityLifecycleCallbacks(this);HOSTS.remove(a);}
    @Override public void onActivityCreated(Activity x,Bundle b){} @Override public void onActivityStarted(Activity x){}
    @Override public void onActivityStopped(Activity x){if(x==a&&!dead)openLifecycle.stopped(SystemClock.elapsedRealtime(),skipResume,showingAd,x.isChangingConfigurations());}
    @Override public void onActivitySaveInstanceState(Activity x,Bundle b){}
    public static final class Picker extends Fragment {ToolGiShell owner;@Override public void onActivityResult(int req,int code,Intent data){super.onActivityResult(req,code,data);if(owner!=null)owner.result(req,code,data);}@Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){super.onRequestPermissionsResult(req,permissions,results);if(owner!=null)owner.permissionResult(req,results);}}
}
