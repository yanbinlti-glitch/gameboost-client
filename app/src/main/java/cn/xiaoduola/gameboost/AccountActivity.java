package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

/** Email registration, account recovery, device ownership and customer orders. */
public final class AccountActivity extends ClientActivity{
    private static final int PICK_AVATAR = 41;
    private static final int OPEN_SUBPAGE = 42;
    private static final int EDIT_DEVICE_NAME = 43;
    private static final int CROP_AVATAR = 44;
    private static final int RETURN_TO_LOGIN = RESULT_FIRST_USER;

    private boolean codeLogin;
    private String authEmailDraft="";
    private String challenge="",challengeEmail="",mode="login",entry="devices";
    private String draftAvatar="bell",draftNickname="",savedAvatar="bell",savedNickname="";
    private String draftOwner="",pickerOwner="",cropOwner="";
    private EditText nicknameInput;
    private boolean profileDraftReady;
    private LinearLayout currentList;
    private String listOwner="";
    private JSONArray orderRows=new JSONArray();
    private OrderTimeline orderTimeline;
    private Bundle orderSavedState;
    private String settingsOwner="";
    private TextView authSubmit,authNotice,devicesCount;
    private String authButtonText="";
    private MotionDialog authProgress;
    private TextView authCodeSend;
    private long authCodeResendAt;
    private boolean requestingAuthCode;
    private AlertDialog authCodeSentDialog;
    private boolean codeSentNoticePending;
    private final android.os.Handler authCodeHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable authCodeTick=this::refreshAuthCodeSend;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        String requested=getIntent().getStringExtra("page");
        entry=requested==null?"devices":requested;
        mode=state==null?entry:state.getString("account_page",entry);
        authEmailDraft=getIntent().getStringExtra("auth_email")==null?"":getIntent().getStringExtra("auth_email");
        if(state!=null){codeLogin=state.getBoolean("auth_quick");authEmailDraft=state.getString("auth_email","");long now=android.os.SystemClock.elapsedRealtime(),saved=state.getLong("auth_code_saved_at",now),deadline=state.getLong("auth_code_resend_at",0);if(now>=saved&&deadline<=now+60000L)authCodeResendAt=deadline;}
        if(state!=null && "profile".equals(mode) && !profileOwner().isEmpty() && profileOwner().equals(state.getString("draft_owner",""))){
            draftAvatar=state.getString("draft_avatar","bell");draftNickname=state.getString("draft_nickname","");
            savedAvatar=state.getString("saved_avatar","bell");savedNickname=state.getString("saved_nickname","");profileDraftReady=true;
            draftOwner=state.getString("draft_owner","");pickerOwner=state.getString("picker_owner","");cropOwner=state.getString("crop_owner","");
        }
        if(state!=null&&"orders".equals(mode))orderSavedState=state;
        render();
        String notice=getIntent().getStringExtra("auth_notice");if("login".equals(mode)&&notice!=null&&!notice.isEmpty())showAuthError(notice);
        if(state!=null&&!AccountClient.logged(this)&&mode.equals(state.getString("account_page"))){challenge=state.getString("auth_challenge","");challengeEmail=state.getString("auth_challenge_email","");}
        if(state!=null&&!AccountClient.logged(this))codeSentNoticePending=state.getBoolean("auth_code_sent_notice",false);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);state.putString("account_page",mode);if(orderTimeline!=null)orderTimeline.save(state);
        if(!AccountClient.logged(this)){
            View email=content.findViewWithTag("auth_email");if(email instanceof EditText)authEmailDraft=((EditText)email).getText().toString();
            state.putBoolean("auth_quick",codeLogin);state.putString("auth_email",authEmailDraft);state.putString("auth_challenge",challenge);state.putString("auth_challenge_email",challengeEmail);
            state.putLong("auth_code_resend_at",authCodeResendAt);state.putLong("auth_code_saved_at",android.os.SystemClock.elapsedRealtime());
            state.putBoolean("auth_code_sent_notice",codeSentNoticePending||authCodeSentDialog!=null&&authCodeSentDialog.isShowing());
        }
        if("profile".equals(mode)){
            captureProfileDraft();state.putString("draft_avatar",draftAvatar);state.putString("draft_nickname",draftNickname);
            state.putString("saved_avatar",savedAvatar);state.putString("saved_nickname",savedNickname);
            state.putString("draft_owner",draftOwner);state.putString("picker_owner",pickerOwner);state.putString("crop_owner",cropOwner);
        }
    }
    @Override void page(String title){dismissCodeSentNotice();authCodeHandler.removeCallbacks(authCodeTick);authCodeSend=null;if(orderTimeline!=null){orderTimeline.close();orderTimeline=null;}super.page(title);}
    @Override protected void onResume(){
        super.onResume();
        refreshAuthCodeSend();
        showCodeSentNotice();
        if("device".equals(mode)&&!profileOwner().equals(getIntent().getStringExtra("device_owner"))){finish();return;}
        if("settings".equals(mode)&&!settingsOwner.equals(profileOwner()))settingsPage();
        if("profile".equals(mode)&&!draftOwner.equals(profileOwner()))profileEditor();
        if(currentList!=null&&currentList.getParent()==content)refreshCurrentList();
    }
    private String profileOwner(){
        return accountOwner(AccountClient.state(this));
    }
    private static String accountOwner(JSONObject state){
        JSONObject account=state.optJSONObject("account");
        return account==null?"":account.optString("email","").trim().toLowerCase(java.util.Locale.ROOT);
    }
    private void render(){
        if("settings".equals(mode)){settingsPage();return;}
        if(!AccountClient.logged(this)){form("register".equals(mode)||"reset".equals(mode)?mode:"login");return;}
        switch(mode){case "orders":orders();break;case "profile":profileEditor();break;case "settings":settingsPage();break;
            case "startup":startupSettingsPage();break;case "recovery":recoveryPage();break;
            case "password":passwordForm();break;case "email":emailForm();break;case "device":selectedDevice();break;default:manage();}
    }
    @Override public void onBackPressed(){
        if(busy){message.setText("正在处理，请完成后再返回；写入超时请先核对结果");return;}
        if("profile".equals(mode) && profileChanged()){
            confirm("放弃资料修改？","尚未保存的头像和昵称将被放弃。",()->{profileDraftReady=false;finish();});return;
        }
        super.onBackPressed();
    }
    /** Each user-opened screen gets a real window, so the OEM owns both transitions. */
    private void openSubpage(String target){
        if(busy)return;
        View email=content.findViewWithTag("auth_email");if(email instanceof EditText)authEmailDraft=((EditText)email).getText().toString();
        startActivityForResult(new Intent(this,AccountActivity.class).putExtra("page",target).putExtra("navigation_child",true).putExtra("auth_email",authEmailDraft),OPEN_SUBPAGE);
    }
    private void returnToLogin(String notice){
        if(getIntent().getBooleanExtra("navigation_child",false)){
            setResult(RETURN_TO_LOGIN,new Intent().putExtra("auth_notice",notice));finish();
        }else{
            startActivity(new Intent(this,AccountActivity.class).putExtra("page","login").putExtra("auth_email",authEmailDraft).putExtra("auth_notice",notice));finish();
        }
    }
    private void openDevice(JSONObject device){
        startActivityForResult(new Intent(this,AccountActivity.class).putExtra("page","device").putExtra("navigation_child",true).putExtra("device_id",device.optString("id")).putExtra("device_owner",profileOwner()),OPEN_SUBPAGE);
    }
    private void selectedDevice(){
        if(!profileOwner().equals(getIntent().getStringExtra("device_owner"))){finish();return;}
        JSONObject profile=AccountClient.state(this).optJSONObject("account_profile");JSONArray devices=profile==null?null:profile.optJSONArray("devices");
        if(devices!=null)for(int i=0;i<devices.length();i++){JSONObject device=devices.optJSONObject(i);if(device!=null&&device.optString("id").equals(getIntent().getStringExtra("device_id"))){deviceDetail(device);return;}}
        finish();
    }
    @Override void error(Exception error){
        if(requestingAuthCode){requestingAuthCode=false;authCodeResendAt=0;refreshAuthCodeSend();}
        clearAuthProgress();
        if(nicknameInput!=null)nicknameInput.setEnabled(true);
        if(error instanceof java.io.IOException){message.setText("网络响应超时或暂不可用，请检查网络后重试；登录状态已保留");showAuthError(message.getText().toString());return;}
        super.error(error);
        showAuthError(message.getText().toString());
    }
    private void showAuthError(String text){
        if(authNotice!=null&&content.findViewWithTag("auth_notice")==authNotice){message.setText("");authNotice.setText(text);authNotice.setVisibility(View.VISIBLE);}
        else message.setText(text);
    }
    private void showAuthProgress(String title){
        clearAuthProgress();
        if(authNotice!=null)authNotice.setVisibility(View.GONE);
        if(authSubmit!=null){authSubmit.setEnabled(false);authSubmit.setText(title);}
        View focused=getCurrentFocus();
        if(focused!=null)((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focused.getWindowToken(),0);
        authProgress=new MotionDialog(this);authProgress.setCancelable(false);
        LinearLayout panel=column();panel.setGravity(Gravity.CENTER);panel.setPadding(dp(24),dp(24),dp(24),dp(24));panel.setBackground(GlassStyle.surface(this,20,GlassStyle.NORMAL));panel.setTag("auth_progress");
        if(UiMotion.enabled()){
            View spinner=new AuthSpinner();spinner.setContentDescription(title);panel.addView(spinner,new LinearLayout.LayoutParams(dp(28),dp(28)));gap(panel,14);
        }
        TextView status=label(title,15,ThemePalette.current().text,true);status.setGravity(Gravity.CENTER);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);panel.addView(status);authProgress.setContentView(panel);
        if(authProgress.getWindow()!=null){authProgress.getWindow().setBackgroundDrawableResource(android.R.color.transparent);authProgress.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);android.view.WindowManager.LayoutParams params=authProgress.getWindow().getAttributes();params.dimAmount=.12f;authProgress.getWindow().setAttributes(params);authProgress.getWindow().setLayout(dp(180),-2);}
        authProgress.show();
    }
    private final class AuthSpinner extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        AuthSpinner(){super(AccountActivity.this);setTag("auth_spinner");setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);float inset=dp(2);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(2.5f));paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setColor(ThemePalette.current().accent);paint.setAlpha(35);canvas.drawOval(inset,inset,getWidth()-inset,getHeight()-inset,paint);paint.setAlpha(255);
            boolean animate=UiMotion.enabled();float rotation=animate?(android.os.SystemClock.uptimeMillis()%850)*360f/850:0;canvas.drawArc(inset,inset,getWidth()-inset,getHeight()-inset,rotation-90,265,false,paint);if(animate&&isShown())postInvalidateOnAnimation();
        }
    }
    private void clearAuthProgress(){
        if(authProgress!=null){authProgress.dismissImmediately();authProgress=null;}
        if(authSubmit!=null){authSubmit.setEnabled(true);authSubmit.setText(authButtonText);}
    }
    @Override protected void onPause(){authCodeHandler.removeCallbacks(authCodeTick);super.onPause();}
    @Override protected void onDestroy(){dismissCodeSentNotice();authCodeHandler.removeCallbacks(authCodeTick);if(orderTimeline!=null)orderTimeline.close();clearAuthProgress();super.onDestroy();}
    private void authenticationComplete(){
        clearAuthProgress();setResult(RESULT_OK);
        if(getIntent().getBooleanExtra("navigation_child",false)||"profile".equals(entry)||"login".equals(entry)||"register".equals(entry)||"reset".equals(entry)){
            android.widget.Toast.makeText(this,"登录成功",android.widget.Toast.LENGTH_SHORT).show();finish();
        }else{mode=entry;render();message.setText("登录及设备关联完成");}
    }
    private void form(String purpose){
        clearAuthProgress();authSubmit=null;authNotice=null;
        currentList=null;if(!"login".equals(purpose)||!"login".equals(mode)){challenge="";challengeEmail="";}mode=purpose;
        boolean login=purpose.equals("login"),quick=login&&codeLogin;
        boolean inlineCode=quick||purpose.equals("register");
        page(login?"邮箱登录":purpose.equals("register")?"注册账号":"找回密码");
        LinearLayout brand=column();brand.setGravity(android.view.Gravity.CENTER);brand.setPadding(0,dp(8),0,dp(20));
        android.widget.ImageView bell=new android.widget.ImageView(this);bell.setImageDrawable(GlassStyle.brandIcon(this));bell.setTag("auth_brand_logo");brand.addView(bell,new LinearLayout.LayoutParams(dp(52),dp(52)));
        gap(brand,12);brand.addView(label(login?"欢迎回到小哆啦":purpose.equals("register")?"开启你的加速之旅":"找回你的账号",23,ThemePalette.current().text,true));
        gap(brand,7);brand.addView(label("小哆啦 · 游戏加速",13,ThemePalette.current().muted,false));
        for(int i=0;i<brand.getChildCount();i++)if(brand.getChildAt(i) instanceof TextView)((TextView)brand.getChildAt(i)).setGravity(android.view.Gravity.CENTER);
        content.addView(brand);
        LinearLayout panel=card();panel.setTag("auth_card");content.addView(panel);
        if(login){
            LinearLayout modes=new LinearLayout(this);modes.setPadding(dp(4),dp(4),dp(4),dp(4));modes.setBackground(GlassStyle.surface(this,16,GlassStyle.NORMAL));
            for(int i=0;i<2;i++){final boolean selected=i==1;TextView tab=label(i==0?"密码登录":"验证码登录",14,codeLogin==selected?ThemePalette.current().accent:ThemePalette.current().muted,true);tab.setGravity(android.view.Gravity.CENTER);tab.setMaxLines(1);tab.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);tab.setMinHeight(dp(48));if(codeLogin==selected)tab.setBackground(GlassStyle.surface(this,13,GlassStyle.SELECTED));tab.setOnClickListener(v->{if(!busy&&codeLogin!=selected){View e=panel.findViewWithTag("auth_email");if(e instanceof EditText)authEmailDraft=((EditText)e).getText().toString();codeLogin=selected;form("login");}});modes.addView(tab,new LinearLayout.LayoutParams(0,-2,1));}panel.addView(modes);gap(panel,20);
        }
        EditText email=input(panel,"邮箱",false);email.setTag("auth_email");email.setInputType(33);email.setText(authEmailDraft.isEmpty()?AccountClient.rememberedEmail(this):authEmailDraft);
        EditText password=quick?null:input(panel,purpose.equals("reset")?"设置新密码（至少 4 个字符）":"密码（至少 4 个字符）",true);
        if(password!=null)password.setTag("auth_password");
        EditText code=login&&!quick?null:inlineCode?authCodeInput(panel):input(panel,"邮箱验证码",false);
        if(code!=null){code.setInputType(2);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            Runnable requestCode=()->{
                if(busy||inlineCode&&(requestingAuthCode||authCodeResendAt>android.os.SystemClock.elapsedRealtime()))return;
                String address=email.getText().toString().trim();authEmailDraft=address;
                if(inlineCode&&address.isEmpty()){showAuthError("请输入邮箱");return;}
                if(purpose.equals("register")&&!validPassword(password.getText().toString())){showAuthError("密码至少需要 4 个字符");return;}
                String secret=password==null?"":password.getText().toString();
                if(inlineCode){requestingAuthCode=true;authCodeResendAt=android.os.SystemClock.elapsedRealtime()+60000L;message.setText("");if(authNotice!=null)authNotice.setVisibility(View.GONE);refreshAuthCodeSend();}
                async(()->AccountClient.call(this,"/api/customer/auth/challenge",AccountClient.data("email",address,"password",secret,"purpose",quick?"login":purpose)),result->{challenge=((JSONObject)result).getString("challenge_id");challengeEmail=address;if(inlineCode){requestingAuthCode=false;message.setText("");refreshAuthCodeSend();codeSentNoticePending=true;showCodeSentNotice();}else message.setText("验证码已受理，请查收邮箱；60 秒后可重发");});
            };
            if(inlineCode){authCodeSend.setOnClickListener(v->requestCode.run());refreshAuthCodeSend();}
            else{TextView send=button(panel,"发送验证码",ThemePalette.current().surface,requestCode);send.setTag("auth_send_code");gap(panel,16);}
        }
        CheckBox agree=new CheckBox(this);agree.setText("同意用户协议和隐私政策");agree.setTextSize(12);agree.setTextColor(ThemePalette.current().muted);agree.setButtonTintList(android.content.res.ColorStateList.valueOf(ThemePalette.current().accent));panel.addView(agree);
        SoftUi.agreement(this,agree,"已阅读并同意《用户协议》与《隐私政策》",()->new PaletteDialogBuilder(this).setTitle("用户协议和隐私政策").setMessage("邮箱用于账号验证与找回密码。密码不在本机保存；凭据和上次邮箱由系统密钥加密存储。设备公钥、线路和订单用于提供授权服务。\n协议版本："+AccountClient.TERMS).setPositiveButton("知道了",null).show());gap(panel,16);
        authNotice=label("",12,ThemePalette.ERROR,false);authNotice.setTag("auth_notice");authNotice.setVisibility(View.GONE);authNotice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);authNotice.setPadding(0,0,0,dp(10));panel.addView(authNotice);
        authButtonText=login?"登录":purpose.equals("register")?"注册并登录":"重置密码";
        authSubmit=button(panel,authButtonText,ThemePalette.current().accent,()->{
            if(busy)return;
            if(!agree.isChecked()){showAuthError("请先阅读并同意用户协议和隐私政策");return;}
            String address=email.getText().toString().trim(),pw=password==null?"":password.getText().toString(),otp=code==null?"":code.getText().toString().trim();authEmailDraft=address;
            if(address.isEmpty()){showAuthError("请输入邮箱");return;}
            if(password!=null&&!validPassword(pw)){showAuthError("密码至少需要 4 个字符");return;}
            if(code!=null&&(!address.equals(challengeEmail)||challenge.isEmpty())){showAuthError("请为当前邮箱发送验证码");return;}
            Runnable submit=()->{showAuthProgress(login?"正在登录…":purpose.equals("register")?"正在注册…":"正在重置…");async(()->{
                if(purpose.equals("reset")){AccountClient.call(this,"/api/customer/auth/reset",AccountClient.data("challenge_id",challenge,"code",otp,"password",pw));return null;}
                String path=purpose.equals("register")?"register":quick?"email-login":"login";
                JSONObject payload=login&&!quick?AccountClient.data("email",address,"password",pw):AccountClient.data("challenge_id",challenge,"code",otp,"terms_version",AccountClient.TERMS);
                JSONObject result=AccountClient.call(this,"/api/customer/auth/"+path,payload);AccountClient.finishLogin(this,result);return result;
            },result->{clearAuthProgress();if(password!=null)password.setText("");if(code!=null)code.setText("");if(purpose.equals("reset")){returnToLogin("密码已重置，请重新登录");}else authenticationComplete();});};
            if(TunnelService.status().active())confirm("停止当前连接？","登录新账号前先停止旧连接，防止设备凭据被覆盖。",()->{TunnelService.disconnect(this);submit.run();});else submit.run();
        });authSubmit.setTag("auth_submit");gap(content,18);
        LinearLayout links=horizontal();String[] words=login?new String[]{"立即注册","忘记密码"}:new String[]{"返回登录",purpose.equals("reset")?"立即注册":"忘记密码"};for(int i=0;i<2;i++){final String target=i==0?(login?"register":"login"):(purpose.equals("reset")?"register":"reset");TextView link=label(words[i],13,ThemePalette.current().muted,false);link.setMinHeight(dp(48));link.setGravity(i==0?Gravity.START|Gravity.CENTER_VERTICAL:Gravity.END|Gravity.CENTER_VERTICAL);link.setOnClickListener(v->{if(!busy){if("login".equals(target))returnToLogin("");else openSubpage(target);}});links.addView(link,new LinearLayout.LayoutParams(0,-2,1));}panel.addView(links);
    }
    private EditText authCodeInput(LinearLayout panel){
        panel.addView(label("邮箱验证码",13,ThemePalette.current().muted,false));gap(panel,7);
        LinearLayout row=horizontal();row.setTag("auth_code_row");row.setMinimumHeight(dp(48));row.setBackground(GlassStyle.inset(this,100));
        EditText code=new EditText(this);code.setTag("auth_code");code.setSaveEnabled(false);code.setSingleLine(true);code.setTextSize(15);code.setTextColor(ThemePalette.current().text);code.setBackgroundColor(0x00000000);code.setPadding(dp(14),dp(12),dp(8),dp(12));code.setMinHeight(dp(48));code.setContentDescription("邮箱验证码");row.addView(code,new LinearLayout.LayoutParams(0,-2,1));
        View divider=new View(this);divider.setBackgroundColor(ThemePalette.current().line);row.addView(divider,new LinearLayout.LayoutParams(dp(1),dp(24)));
        authCodeSend=label("发送验证码",14,ThemePalette.current().accent,true);authCodeSend.setTag("auth_send_code");authCodeSend.setGravity(Gravity.CENTER);authCodeSend.setMinHeight(dp(48));authCodeSend.setPadding(dp(8),0,dp(8),0);authCodeSend.setMaxLines(1);authCodeSend.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);authCodeSend.setFocusable(true);UiMotion.bindPress(authCodeSend);row.addView(authCodeSend,new LinearLayout.LayoutParams(dp(getResources().getConfiguration().fontScale>1.3f?124:112),-1));
        panel.addView(row,new LinearLayout.LayoutParams(-1,-2));gap(panel,14);return code;
    }
    private void refreshAuthCodeSend(){
        authCodeHandler.removeCallbacks(authCodeTick);
        if(authCodeSend==null||isDestroyed()||content.findViewWithTag("auth_send_code")!=authCodeSend)return;
        long left=Math.max(0,authCodeResendAt-android.os.SystemClock.elapsedRealtime());long seconds=(left+999)/1000;
        boolean ready=left==0&&!requestingAuthCode;
        authCodeSend.setText(seconds>0?seconds+" 秒":requestingAuthCode?"发送中…":authCodeResendAt>0?"重新发送":"发送验证码");
        authCodeSend.setEnabled(ready);authCodeSend.setTextColor(ready?ThemePalette.current().accent:ThemePalette.current().muted);authCodeSend.setContentDescription(seconds>0?seconds+" 秒后可重新发送验证码":requestingAuthCode?"正在发送验证码":"发送验证码");
        if(visible&&!isFinishing()&&(left>0||requestingAuthCode))authCodeHandler.postDelayed(authCodeTick,left>0?Math.min(1000,left):1000);
    }
    private void showCodeSentNotice(){
        if(!codeSentNoticePending||!visible||isFinishing()||isDestroyed()||!("register".equals(mode)||"login".equals(mode)&&codeLogin)||authCodeSend==null)return;
        if(authCodeSentDialog!=null&&authCodeSentDialog.isShowing()){codeSentNoticePending=false;return;}
        AlertDialog notice=new PaletteDialogBuilder(this).setTitle("验证码已发送").setMessage("请查收邮箱。如未收到，可在倒计时结束后重新发送。").setPositiveButton("知道了",null).create();authCodeSentDialog=notice;
        notice.setOnDismissListener(d->{if(authCodeSentDialog==notice)authCodeSentDialog=null;});notice.show();codeSentNoticePending=false;
    }
    private void dismissCodeSentNotice(){codeSentNoticePending=false;if(authCodeSentDialog!=null){authCodeSentDialog.dismiss();authCodeSentDialog=null;}}
    /** Device overview only: account maintenance lives in settings. */
    private void manage(){
        manage(true);
    }
    private void manage(boolean refreshOnEntry){
        JSONObject state=AccountClient.state(this);
        if(accountOwner(state).isEmpty()){form("login");return;}
        enterList("devices","设备中心",state);
        devicesCount=pageAction("",()->{});devicesCount.setClickable(false);devicesCount.setTextColor(ThemePalette.current().muted);
        content.setClipChildren(false);content.setClipToPadding(false);((android.view.ViewGroup)content.getParent()).setClipChildren(false);((android.view.ViewGroup)content.getParent()).setClipToPadding(false);
        renderDevices(currentList,state.optJSONObject("account_profile"));
        if(visible&&refreshOnEntry)refreshCurrentList();
    }
    private void enterList(String screen,String title,JSONObject state){
        mode=screen;
        page(title);
        listOwner=accountOwner(state);
        currentList=column();
        content.addView(currentList);
        pullToRefresh(this::refreshCurrentList);
    }
    private boolean ownsList(LinearLayout list,String owner){
        if(list!=currentList||list.getParent()!=content)return false;
        String activeOwner=profileOwner();
        if(owner.equals(activeOwner)&&!activeOwner.isEmpty())return true;
        if(activeOwner.isEmpty())form("login");
        else render();
        return false;
    }
    private Work ownedWork(String owner,Work work){
        return ()->{
            if(!owner.equals(profileOwner()))return null;
            try{return work.run();}
            catch(Exception failure){
                // A failed token refresh may clear the account. Let the page discard its old rows.
                if(!owner.equals(profileOwner()))return null;
                throw failure;
            }
        };
    }
    private void refreshCurrentList(){
        LinearLayout list=currentList;
        if(list==null||list.getParent()!=content){finishPullRefresh();return;}
        String owner=listOwner;
        if(!ownsList(list,owner)||isRefreshing())return;
        if("orders".equals(mode)){if(orderTimeline!=null)orderTimeline.refresh();else finishPullRefresh();return;}
        refresh(ownedWork(owner,()->AccountClient.deviceProfile(this,owner)),result->{if(ownsList(list,owner)&&result!=null)renderDevices(list,(JSONObject)result);});
    }

    private void renderDevices(LinearLayout container,JSONObject profile){
        if(profile==null)return;
        LinearLayout list=column();list.setClipChildren(false);list.setClipToPadding(false);container.setClipChildren(false);container.setClipToPadding(false);
        String owner=container==currentList?listOwner:profileOwner(),localId=AccountClient.state(this).optString("account_device_id");int version=renderVersion;
        JSONArray devices=profile.optJSONArray("devices");if(devices==null)devices=new JSONArray();int count=0,maximum=profile.optInt("max_devices",0);
        for(int i=0;i<devices.length();i++){JSONObject d=devices.optJSONObject(i);if(d!=null&&d.optInt("enabled")==1)count++;}
        String quota="已关联 "+count+(maximum>0?" / "+maximum:"")+" 台设备";list.setContentDescription(quota);
        if(container==currentList&&devicesCount!=null){devicesCount.setText(maximum>0?getString(R.string.device_count_bounded,count,maximum):getString(R.string.device_count_unbounded,count));devicesCount.setContentDescription(quota);}
        for(int i=0;i<devices.length();i++){
            JSONObject device=devices.optJSONObject(i);if(device==null||device.optInt("enabled")!=1)continue;
            boolean local=isLocalDevice(device);LinearLayout tile=card();tile.setOrientation(LinearLayout.HORIZONTAL);tile.setGravity(Gravity.CENTER_VERTICAL);tile.setMinimumHeight(dp(64));tile.setPadding(dp(12),dp(8),dp(8),dp(8));tile.setBackground(GlassStyle.surface(this,18,GlassStyle.NORMAL));GlassStyle.softShadow(tile,6);tile.setTag("device_tile_"+device.optString("id"));
            FrameLayout badge=new FrameLayout(this);badge.setBackground(GlassStyle.inset(this,8));badge.addView(new IconView(this,"phone",ThemePalette.current().muted),new FrameLayout.LayoutParams(dp(20),dp(26),Gravity.CENTER));tile.addView(badge,new LinearLayout.LayoutParams(dp(28),dp(32)));
            double lastSeen=device.optDouble("last_seen",0);long age=System.currentTimeMillis()/1000-(long)lastSeen;String suffix=local?"当前设备":lastSeen>0&&age>=86400&&age<172800?"昨天":MessageHub.relative(lastSeen);String name=device.optString("name","Android 设备");TextView title=label(name+(suffix.isEmpty()?"":" · "+suffix),14,ThemePalette.current().text,false);title.setPadding(dp(10),0,dp(8),0);title.setGravity(Gravity.CENTER_VERTICAL);title.setMaxLines(getResources().getConfiguration().fontScale>1.3f?2:1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            if(local){TextView status=label("本机",11,0xFFFFFFFF,true);status.setGravity(Gravity.CENTER);status.setPadding(dp(10),dp(4),dp(10),dp(4));status.setBackground(GlassStyle.gradient(this,14,new int[]{0xFF25B9A5,0xFF25B9A5},0,0));status.setTag("device_status_"+device.optString("id"));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMarginEnd(dp(6));tile.addView(status,lp);}
            else{FrameLayout remove=new FrameLayout(this);remove.setTag("device_delete_"+device.optString("id"));TextView caption=label("删除",11,ThemePalette.current().dark?0xFFFFA7B5:0xFFC65F72,true);caption.setGravity(Gravity.CENTER);caption.setPadding(dp(10),dp(5),dp(10),dp(5));caption.setBackground(GlassStyle.pill(this,ThemePalette.ERROR));remove.addView(caption,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));remove.setContentDescription("删除设备 "+name);remove.setFocusable(true);remove.setOnClickListener(v->{if(!busy&&version==renderVersion&&owner.equals(profileOwner()))confirmDeleteDevice(device,owner,localId);});tile.addView(remove,new LinearLayout.LayoutParams(dp(48),dp(48)));}
            tile.setContentDescription(name+"，"+(local?"当前设备，":"")+"点击修改名称");tile.setFocusable(true);tile.setOnClickListener(v->{if(busy||version!=renderVersion)return;if(owner.equals(profileOwner()))openDeviceName(device,owner,localId);else render();});
            list.addView(tile,new LinearLayout.LayoutParams(-1,-2));gap(list,12);
        }
        if(count==0){LinearLayout empty=card();empty.addView(label("暂无已关联设备",16,ThemePalette.current().text,true));gap(empty,6);empty.addView(label("可在设置 → 设备与连接修复中重新登记本机",13,ThemePalette.current().muted,false));list.addView(empty);}
        container.removeAllViews();container.addView(list);
    }
    private void openDeviceName(JSONObject device,String owner,String localId){
        startActivityForResult(new Intent(this,DeviceNameActivity.class).putExtra("device_id",device.optString("id")).putExtra("device_owner",owner).putExtra("local_id",localId),EDIT_DEVICE_NAME);
    }
    private void confirmDeleteDevice(JSONObject device,String owner,String localId){
        android.text.SpannableString deleteLabel=new android.text.SpannableString("删除");deleteLabel.setSpan(new android.text.style.ForegroundColorSpan(ThemePalette.ERROR),0,deleteLabel.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        AlertDialog dialog=new PaletteDialogBuilder(this).setTitle("删除设备？").setMessage("删除「"+device.optString("name","此设备")+"」后，该设备的登录与加速授权将被撤销，再次使用需要重新登录关联。").setNegativeButton("取消",null).setPositiveButton(deleteLabel,(d,w)->{
            if(!owner.equals(profileOwner())||!localId.equals(AccountClient.state(this).optString("account_device_id"))){render();return;}
            async(ownedWork(owner,()->{AccountClient.call(this,"/api/customer/devices/"+device.getString("id")+"/revoke",AccountClient.data());return AccountClient.profile(this);}),result->{if(result!=null&&currentList!=null&&ownsList(currentList,owner)){renderDevices(currentList,(JSONObject)result);android.widget.Toast.makeText(this,"设备已删除",android.widget.Toast.LENGTH_SHORT).show();}});
        }).create();dialog.setOnShowListener(d->{PaletteDialogBuilder.style(dialog);PaletteDialogBuilder.destructive(dialog);});dialog.show();
    }
    private boolean isLocalDevice(JSONObject device){return device.optString("id").equals(AccountClient.state(this).optString("account_device_id","-"));}
    private void deviceDetail(JSONObject device){
        currentList=null;
        mode="device";page("设备详情");boolean local=isLocalDevice(device);
        LinearLayout hero=column();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setPadding(0,dp(18),0,dp(22));
        hero.addView(new GlassArtworkView(this,"phone"),new LinearLayout.LayoutParams(dp(52),dp(64)));gap(hero,18);
        LinearLayout identity=horizontal();identity.setGravity(Gravity.CENTER);
        TextView name=label(device.optString("name","Android 设备"),20,ThemePalette.current().text,true);name.setGravity(Gravity.CENTER);
        identity.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(local){TextView localTag=label("本机",11,ThemePalette.current().accent,false);localTag.setPadding(dp(8),dp(4),dp(8),dp(4));localTag.setBackground(GlassStyle.pill(this,ThemePalette.current().accent));LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(-2,-2);badge.setMarginStart(dp(8));identity.addView(localTag,badge);}
        hero.addView(identity,new LinearLayout.LayoutParams(-1,-2));content.addView(hero);
        LinearLayout info=compactCard();infoRow(info,"关联状态",device.optInt("enabled")==1?"已关联":"已撤销");
        infoRow(info, "设备类型", DeviceDisplay.typeLabel(device));
        LinearLayout nameRow = infoRow(info, "设备名称", device.optString("name", "Android 设备"));
        if (device.optInt("enabled") == 1) {
            String owner = profileOwner();
            String localId = AccountClient.state(this).optString("account_device_id");
            addDeviceNameEdit(nameRow, device, owner, localId);
        }
        if (!device.isNull("model") && !device.isNull("custom_name")) {
            infoRow(info, "系统型号", device.optString("model"));
        }
        if(device.optDouble("last_seen",0)>0)timeRow(info,beijing(device.optDouble("last_seen")));
        content.addView(info);gap(content,18);
        content.addView(label("移除设备将撤销该设备的连接授权"+(local?"，本机将生成新身份并要求重新登录":""),13,ThemePalette.current().muted,false));gap(content,20);
        TextView remove=button(content,"移除此设备",ThemePalette.current().surface,()->confirm("移除此设备？",local?"本机连接将停止，撤销本机授权后将生成新的本机身份，并要求重新登录。":"该设备不能再使用原授权连接。",()->{
            if(local)TunnelService.disconnect(this);
            async(()->{
                if(local){AccountClient.prepareNewDevice(this);return null;}
                AccountClient.call(this,"/api/customer/devices/"+device.getString("id")+"/revoke",AccountClient.data());
                return AccountClient.profile(this);
            },r->{if(local){form("login");message.setText("本机设备已移除，请重新登录登记");}else{setResult(RESULT_OK);finish();}});
        }));remove.setTextColor(ThemePalette.ERROR);
    }
    private void addDeviceNameEdit(LinearLayout row, JSONObject device, String owner, String localId) {
        FrameLayout edit = new FrameLayout(this);
        edit.setContentDescription("修改设备名称");
        edit.setFocusable(true);
        edit.setTag("device_name_edit");
        edit.setForeground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(ThemePalette.tonal(ThemePalette.C_20FFFFFF)), null, new android.graphics.drawable.ColorDrawable(ThemePalette.tonal(ThemePalette.C_FFFFFFFF))));
        edit.addView(new IconView(this, "edit", ThemePalette.current().accent),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        row.addView(edit, new LinearLayout.LayoutParams(dp(48), dp(48)));
        edit.setOnClickListener(v -> {
            if (!busy) editDeviceName(device, owner, localId);
        });
    }

    private void editDeviceName(JSONObject device, String owner, String localId) {
        if (owner.isEmpty() || !owner.equals(profileOwner())) {
            manage();
            return;
        }
        LinearLayout form = column();
        form.setPadding(0, 0, 0, 0);
        EditText field = input(form, "设备名称", false);
        field.setHint("最多 " + DeviceDisplay.NAME_LIMIT + " 个字符");
        field.setHintTextColor(ThemePalette.current().muted);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(DeviceDisplay.NAME_LIMIT * 2)});
        field.setText(device.optString("name", ""));
        field.selectAll();
        AlertDialog.Builder builder = new PaletteDialogBuilder(this)
                .setTitle("修改设备名称").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("保存", null);
        if (!device.isNull("custom_name")) {
            builder.setNeutralButton("恢复默认", (dialog, which) -> saveDeviceName(device, owner, localId, null));
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            PaletteDialogBuilder.style(dialog);
            TextView save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String value = field.getText().toString().trim();
                if (value.isEmpty() || value.codePointCount(0, value.length()) > DeviceDisplay.NAME_LIMIT) {
                    field.setError("请输入 1～" + DeviceDisplay.NAME_LIMIT + " 个字符");
                    return;
                }
                dialog.dismiss();
                saveDeviceName(device, owner, localId, value);
            });
        });
        dialog.show();
    }

    private void saveDeviceName(JSONObject device, String owner, String localId, String value) {
        async(() -> AccountClient.renameDevice(this, owner, localId, device.optString("id"), value), result -> {
            if (!owner.equals(profileOwner()) ||
                    !localId.equals(AccountClient.state(this).optString("account_device_id"))) {
                manage();
                return;
            }
            deviceDetail((JSONObject)result);
            message.setText(value == null ? "已恢复默认名称" : "设备名称已保存");
        });
    }

    private LinearLayout horizontal(){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);return row;}
    private LinearLayout compactCard(){LinearLayout box=card();box.setPadding(dp(14),0,dp(14),0);return box;}
    private void sectionTitle(String title){gap(content,12);content.addView(label(title,13,ThemePalette.current().muted,true));gap(content,10);}
    private void line(LinearLayout group){View divider=new View(this);divider.setBackgroundColor(ThemePalette.current().line);group.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));}
    private LinearLayout infoRow(LinearLayout group,String title,String value){
        if(group.getChildCount()>0)line(group);LinearLayout row=horizontal();row.setMinimumHeight(dp(54));
        TextView name=label(title,14,ThemePalette.current().muted,false);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView text=label(value,14,ThemePalette.current().text,false);text.setGravity(Gravity.END);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));group.addView(row);
        return row;
    }
    private void timeRow(LinearLayout group,String value){
        if(group.getChildCount()>0)line(group);LinearLayout row=column();row.setPadding(0,dp(13),0,dp(13));
        row.addView(label("最近上报 · 北京时间",12,ThemePalette.current().muted,false));gap(row,7);
        TextView time=label(value,14,ThemePalette.current().text,false);time.setSingleLine(true);
        time.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);row.addView(time,new LinearLayout.LayoutParams(-1,-2));group.addView(row);
    }
    private void menu(LinearLayout group,String icon,String title,String subtitle,int color,Runnable action){
        if(group.getChildCount()>0)line(group);LinearLayout row=horizontal();row.setMinimumHeight(dp(subtitle.isEmpty()?56:76));row.setPadding(0,dp(10),0,dp(10));
        row.addView(SoftUi.badge(this,icon));
        LinearLayout words=column();words.setPadding(dp(12),0,dp(8),0);words.addView(label(title,15,color,false));
        if(!subtitle.isEmpty()){gap(words,4);words.addView(label(subtitle,12,ThemePalette.current().muted,false));}row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(new IconView(this,"chevron",ThemePalette.current().muted),new LinearLayout.LayoutParams(dp(16),dp(16)));
        row.setOnClickListener(v->{if(!busy)action.run();});row.setFocusable(true);row.setContentDescription(title+(subtitle.isEmpty()?"":"，"+subtitle));group.addView(row);
    }
    private void settingsPage(){
        settingsOwner=profileOwner();
        mode="settings";page("系统设置");content.addView(SoftUi.appearance(this));gap(content,14);content.addView(SoftUi.row(this,"brush","主题与外观","颜色、底栏与字体",()->open(ThemeSettingsActivity.class)));gap(content,14);
        LinearLayout quick=compactCard();menu(quick,"pulse","启动设置","",ThemePalette.current().text,()->openSubpage("startup"));menu(quick,"repair","设备与连接修复","",ThemePalette.current().text,()->openSubpage("recovery"));menu(quick,"log","日志与诊断","",ThemePalette.current().text,()->open(LogsActivity.class));content.addView(quick);gap(content,14);
        if(!AccountClient.logged(this)){content.addView(SoftUi.row(this,"shield","账号与安全","登录后管理账号",()->openSubpage("login")));return;}
        sectionTitle("账号与安全");LinearLayout security=compactCard();
        menu(security,"shield","修改密码","",ThemePalette.current().text,()->openSubpage("password"));
        menu(security,"devices","退出其他设备","",ThemePalette.current().text,()->confirm("退出其他设备？","其他登录会话和相关连接授权将被撤销。",()->async(()->AccountClient.call(this,"/api/customer/logout-others",AccountClient.data()),r->message.setText("其他设备已退出"))));content.addView(security);
        gap(content,20);
        LinearLayout account=compactCard();
        menu(account,"logout","退出登录","",ThemePalette.ERROR,()->confirm("退出登录？","将停止当前连接并撤销本次会话。",()->{TunnelService.disconnect(this);async(()->{AccountClient.logout(this);return null;},r->form("login"));}));
        menu(account,"person","账号注销","",ThemePalette.current().text,()->open(ClosureActivity.class));content.addView(account);
    }
    private void startupSettingsPage(){
        mode="startup";page("启动设置");
        LinearLayout group=compactCard();
        LinearLayout row=horizontal();
        row.setMinimumHeight(dp(76));
        row.setPadding(0,dp(12),0,dp(12));
        LinearLayout words=column();
        words.setPadding(0,0,dp(12),0);
        words.addView(label("双网加速",15,ThemePalette.current().text,false));
        gap(words,5);
        String description="加速时自动检测 Wi-Fi 和移动数据。两路都可用时双发，可能增加移动数据用量。";
        words.addView(label(description,12,ThemePalette.current().muted,false));
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        Switch toggle=new Switch(this);
        toggle.setTag("dual_network_switch");
        toggle.setContentDescription("双网加速，"+description);
        toggle.setChecked(StartupSettings.dualNetwork(this));
        int[][] states={{android.R.attr.state_checked},{}};
        toggle.setThumbTintList(new ColorStateList(states,new int[]{ThemePalette.current().accent,ThemePalette.tonal(ThemePalette.C_FFB8C6D5)}));
        toggle.setTrackTintList(new ColorStateList(states,new int[]{ThemePalette.tonal(ThemePalette.C_FF386F65),ThemePalette.tonal(ThemePalette.C_FF304A61)}));
        toggle.setOnCheckedChangeListener((view,checked)->StartupSettings.setDualNetwork(this,checked));
        row.addView(toggle);
        group.addView(row);
        line(group);
        LinearLayout autoRow=horizontal();
        autoRow.setMinimumHeight(dp(76));autoRow.setPadding(0,dp(12),0,dp(12));
        LinearLayout autoWords=column();autoWords.setPadding(0,0,dp(12),0);
        autoWords.addView(label("自动启动游戏",15,ThemePalette.current().text,false));gap(autoWords,5);
        String autoDescription="加速就绪后自动打开当前游戏。关闭后可手动点击「打开游戏」。";
        autoWords.addView(label(autoDescription,12,ThemePalette.current().muted,false));
        autoRow.addView(autoWords,new LinearLayout.LayoutParams(0,-2,1));
        Switch autoToggle=new Switch(this);autoToggle.setTag("auto_launch_game_switch");
        autoToggle.setContentDescription("自动启动游戏，"+autoDescription);
        autoToggle.setChecked(StartupSettings.autoLaunchGame(this));
        autoToggle.setThumbTintList(new ColorStateList(states,new int[]{ThemePalette.current().accent,ThemePalette.tonal(ThemePalette.C_FFB8C6D5)}));
        autoToggle.setTrackTintList(new ColorStateList(states,new int[]{ThemePalette.tonal(ThemePalette.C_FF386F65),ThemePalette.tonal(ThemePalette.C_FF304A61)}));
        autoToggle.setOnCheckedChangeListener((view,checked)->StartupSettings.setAutoLaunchGame(this,checked));
        autoRow.addView(autoToggle);group.addView(autoRow);
        content.addView(group);
    }
    private void mainPage(String page){startActivity(new Intent(this,MainActivity.class).putExtra("page",page).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
    private void recoveryPage(){
        mode="recovery";page("设备与连接修复");
        content.addView(label("遇到设备登记或连接问题时使用",13,ThemePalette.current().muted,false));gap(content,18);
        LinearLayout options=compactCard();
        menu(options,"pulse","重新登记本机设备","重新关联当前账号与本机设备",ThemePalette.current().text,()->confirm("重新登记本机设备？","将先停止当前连接，再核对本机设备登记。",()->{TunnelService.disconnect(this);async(()->{AccountClient.finishLogin(this,AccountClient.state(this).getJSONObject("account"));return null;},r->message.setText("本机设备已重新登记"));}));
        menu(options,"shield","重建本机设备身份","撤销旧设备授权并要求重新登录",ThemePalette.ERROR,()->confirm("重建设备身份？","将撤销本机旧设备授权，生成新设备身份并要求重新输入邮箱密码登录。",()->{TunnelService.disconnect(this);async(()->{AccountClient.prepareNewDevice(this);return null;},r->form("login"));}));
        content.addView(options);gap(content,20);LinearLayout hint=card();hint.addView(label("操作前请先断开加速，重要操作将再次确认",13,ThemePalette.current().muted,false));content.addView(hint);
    }
    private void profileEditor(){
        String owner=profileOwner();
        if(owner.isEmpty()){
            profileDraftReady=false;draftOwner="";pickerOwner="";cropOwner="";draftNickname="";draftAvatar="bell";nicknameInput=null;form("login");return;
        }
        mode="profile";
        if(!profileDraftReady||!owner.equals(draftOwner)){
            nicknameInput=null;pickerOwner="";cropOwner="";draftOwner=owner;
            JSONObject cached=AccountClient.state(this).optJSONObject("account_profile"),profile=cached==null?null:cached.optJSONObject("profile");
            draftNickname=profile==null?"":profile.optString("nickname","");draftAvatar=AccountProfile.avatar(this);
            savedNickname=draftNickname;savedAvatar=draftAvatar;profileDraftReady=true;
        }
        page("编辑资料");pageAction("保存",this::saveProfile);
        LinearLayout hero=column();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setPadding(0,dp(16),0,dp(24));
        hero.addView(AccountProfile.avatarView(this,96,draftAvatar),new LinearLayout.LayoutParams(dp(96),dp(96)));gap(hero,12);
        TextView change=label("更换头像",14,ThemePalette.current().accent,true);change.setMinHeight(dp(48));change.setGravity(Gravity.CENTER);change.setOnClickListener(v->{if(!busy)pickAvatar();});hero.addView(change);content.addView(hero);
        nicknameInput=input(content,"昵称",false);nicknameInput.setText(draftNickname);nicknameInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});nicknameInput.setHint("填写昵称，最多32个字符");
        content.addView(label("昵称用于个人资料展示",12,ThemePalette.current().muted,false));gap(content,22);
        LinearLayout info=compactCard();infoRow(info,"邮箱",AccountProfile.maskedEmail(this));content.addView(info);gap(content,22);
        content.addView(label("选择头像",16,ThemePalette.current().text,true));gap(content,14);LinearLayout choices=horizontal();
        for(String avatar:new String[]{"bell","mountain","wave"}){
            LinearLayout choice=column();choice.setPadding(dp(4),dp(4),dp(4),dp(4));choice.setGravity(Gravity.CENTER);choice.setBackground(shape(avatar.equals(draftAvatar)?ThemePalette.tonal(ThemePalette.C_FF245A55):ThemePalette.current().surface));
            choice.addView(AccountProfile.avatarView(this,50,avatar),new LinearLayout.LayoutParams(dp(50),dp(50)));
            choice.setContentDescription((avatar.equals("bell")?"铃铛":avatar.equals("mountain")?"山峰":"海浪")+"头像"+(avatar.equals(draftAvatar)?"，已选择":""));
            choice.setOnClickListener(v->{if(!busy){captureProfileDraft();draftAvatar=avatar;profileEditor();}});choice.setFocusable(true);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginEnd(dp(8));choices.addView(choice,lp);
        }
        TextView album=label("相册",14,ThemePalette.current().text,false);album.setMinHeight(dp(58));album.setGravity(Gravity.CENTER);album.setBackground(shape(ThemePalette.current().surface));album.setOnClickListener(v->{if(!busy)pickAvatar();});choices.addView(album,new LinearLayout.LayoutParams(0,-1,1));content.addView(choices);
        gap(content,18);content.addView(label("头像与昵称保存后随账号同步",12,ThemePalette.current().muted,false));
    }
    private void captureProfileDraft(){if(nicknameInput!=null&&draftOwner.equals(profileOwner()))draftNickname=nicknameInput.getText().toString();}
    private boolean profileChanged(){if(!draftOwner.equals(profileOwner()))return false;captureProfileDraft();return !draftNickname.equals(savedNickname)||!draftAvatar.equals(savedAvatar);}
    private void saveProfile(){
        if(draftOwner.isEmpty()||!draftOwner.equals(profileOwner())){profileEditor();message.setText("账号已变更，请重新编辑资料");return;}
        captureProfileDraft();final String nickname=draftNickname.trim(),avatar=draftAvatar,owner=draftOwner;
        if(nickname.isEmpty()||nickname.codePointCount(0,nickname.length())>32){message.setText("昵称需为1～32个字符");return;}
        for(int i=0;i<nickname.length();i++)if(Character.isISOControl(nickname.charAt(i))){message.setText("昵称不能包含控制字符");return;}
        nicknameInput.setEnabled(false);
        async(()->{
            JSONObject response;
            try{response=AccountClient.saveProfile(this,AccountClient.data("nickname",nickname,"avatar",avatar),owner);}
            catch(AccountClient.Error e){if(e.status==404)throw new IllegalStateException("主平台尚不支持个人资料，请升级主平台后再保存");throw e;}
            catch(java.net.SocketTimeoutException e){throw new IllegalStateException("保存结果待核对，请返回个人中心刷新后确认");}
            return response;
        },r->{if(!owner.equals(profileOwner())){profileEditor();return;}draftNickname=nickname;savedNickname=nickname;savedAvatar=avatar;profileEditor();new PaletteDialogBuilder(this).setTitle("个人资料已保存").setPositiveButton("知道了",null).show();});
    }
    private void pickAvatar(){
        if(!draftOwner.equals(profileOwner())||draftOwner.isEmpty()){profileEditor();return;}
        captureProfileDraft();pickerOwner=draftOwner;
        if(android.os.Build.VERSION.SDK_INT>=33){
            try{startActivityForResult(new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),PICK_AVATAR);return;}
            catch(android.content.ActivityNotFoundException ignored){}
            catch(SecurityException e){pickerOwner="";avatarAccessError();return;}
        }
        Intent choose=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(choose,PICK_AVATAR);}
        catch(android.content.ActivityNotFoundException e){pickerOwner="";new PaletteDialogBuilder(this).setTitle("无法打开相册").setMessage("未找到可用的图片选择器，请选择预设头像。").setPositiveButton("知道了",null).show();}
        catch(SecurityException e){pickerOwner="";avatarAccessError();}
    }
    private void avatarAccessError(){new PaletteDialogBuilder(this).setTitle("无法访问照片").setMessage("请重新打开系统相册，选择并授权要使用的照片。").setPositiveButton("知道了",null).show();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==EDIT_DEVICE_NAME){if(result==RESULT_OK&&currentList!=null&&ownsList(currentList,listOwner)){renderDevices(currentList,AccountClient.state(this).optJSONObject("account_profile"));}return;}
        if(request==OPEN_SUBPAGE){
            if(result==RETURN_TO_LOGIN){String notice=data==null?"":data.getStringExtra("auth_notice");if("login".equals(mode)){if(notice!=null&&!notice.isEmpty())showAuthError(notice);}else returnToLogin(notice==null?"":notice);}
            else if(result==RESULT_OK&&AccountClient.logged(this)){if("login".equals(mode)||"register".equals(mode)||"reset".equals(mode))authenticationComplete();else if("settings".equals(mode))settingsPage();}
            return;
        }
        if(request==CROP_AVATAR){
            String owner=cropOwner;cropOwner="";
            if(data==null||!"profile".equals(mode)||owner.isEmpty()||!owner.equals(draftOwner)||!owner.equals(profileOwner())||!owner.equals(data.getStringExtra(AvatarCropActivity.OWNER)))return;
            if(result==AvatarCropActivity.SELECT_AGAIN){pickAvatar();return;}
            String avatar=data.getStringExtra(AvatarCropActivity.AVATAR);
            if(result!=RESULT_OK||avatar==null||!avatar.startsWith("data:image/jpeg;base64,")||avatar.length()>96*1024)return;
            captureProfileDraft();draftAvatar=avatar;profileEditor();
            return;
        }
        if(request!=PICK_AVATAR)return;
        final String owner=pickerOwner;pickerOwner="";
        if(result!=RESULT_OK||data==null||data.getData()==null||!"profile".equals(mode)||owner.isEmpty()||!owner.equals(draftOwner)||!owner.equals(profileOwner()))return;
        if(!"content".equals(data.getData().getScheme())){avatarAccessError();return;}
        captureProfileDraft();cropOwner=owner;
        Intent crop=new Intent(this,AvatarCropActivity.class).setData(data.getData()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(AvatarCropActivity.OWNER,owner);
        try{startActivityForResult(crop,CROP_AVATAR);}catch(SecurityException e){cropOwner="";avatarAccessError();}
    }
    private String beijing(double epoch){java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.CHINA);fmt.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));return fmt.format(new java.util.Date((long)(epoch*1000)));}
    private String days(double seconds){return String.format(java.util.Locale.CHINA,"%.1f 天",seconds/86400);}
    private EditText securityInput(String title,boolean secret){
        EditText field=input(content,title,secret);
        if(!ThemePalette.current().dark){
            field.setBackground(securityField(field.hasFocus()));
            field.setOnFocusChangeListener((view,focused)->field.setBackground(securityField(focused)));
        }
        return field;
    }
    private android.graphics.drawable.GradientDrawable securityField(boolean focused){
        android.graphics.drawable.GradientDrawable frame=new android.graphics.drawable.GradientDrawable();
        frame.setColor(0xFFFFFFFF);frame.setCornerRadius(dp(100));
        frame.setStroke(dp(focused?1.5f:1),focused?ThemePalette.current().accent:0xFFCCD6E3);return frame;
    }
    private void securityRequest(String title,TextView submit,Work task,Done done){
        if(busy)return;
        authSubmit=submit;authButtonText=submit.getText().toString();showAuthProgress(title);
        async(task,result->{clearAuthProgress();done.run(result);});
    }
    private void securityComplete(String notice){
        form("login");android.widget.Toast.makeText(this,notice,android.widget.Toast.LENGTH_SHORT).show();
    }
    private static boolean validPassword(String value){return value.codePointCount(0,value.length())>=4;}
    private void passwordForm(){
        mode="password";page("修改密码");
        EditText old=securityInput("当前密码",true),next=securityInput("新密码（至少 4 个字符）",true);
        old.setTag("security_old_password");next.setTag("security_new_password");
        button(content,"确认修改并重新登录",ThemePalette.current().accent,()->{
            String a=old.getText().toString(),b=next.getText().toString();
            if(!validPassword(b)){message.setText("密码至少需要 4 个字符");return;}
            confirm("修改密码？","旧会话和当前连接将失效。",()->{
                if(busy)return;
                TunnelService.disconnect(this);
                securityRequest("正在修改密码…",content.findViewWithTag("security_submit"),()->{
                    AccountClient.call(this,"/api/customer/password",AccountClient.data("old_password",a,"password",b));
                    try{AccountClient.logout(this);}catch(Exception ignored){}return null;
                },r->securityComplete("密码修改成功，请重新登录"));
            });
        }).setTag("security_submit");
    }
    private void emailForm(){
        mode="email";page("修改邮箱");challenge="";
        EditText email=securityInput("新邮箱",false),code=securityInput("验证码",false),pw=securityInput("当前密码",true);
        email.setTag("security_email");code.setTag("security_code");pw.setTag("security_password");
        button(content,"发送新邮箱验证码",ThemePalette.current().surface,()->{
            String address=email.getText().toString();
            securityRequest("正在发送验证码…",content.findViewWithTag("security_send"),
                    ()->AccountClient.call(this,"/api/customer/auth/challenge",AccountClient.data("email",address,"purpose","email")),r->{
                challenge=((JSONObject)r).getString("challenge_id");challengeEmail=address;message.setText("验证码发送请求已受理");
            });
        }).setTag("security_send");
        gap(content,15);
        button(content,"验证并修改",ThemePalette.current().accent,()->{
            if(!email.getText().toString().equals(challengeEmail)||challenge.isEmpty()){message.setText("请先发送验证码");return;}
            String otp=code.getText().toString(),pass=pw.getText().toString();
            confirm("更换邮箱？","验证后将退出旧会话，请使用新邮箱重新登录。",()->{
                if(busy)return;
                TunnelService.disconnect(this);
                securityRequest("正在修改邮箱…",content.findViewWithTag("security_submit"),()->{
                    AccountClient.call(this,"/api/customer/email",AccountClient.data("challenge_id",challenge,"code",otp,"password",pass));
                    try{AccountClient.logout(this);}catch(Exception ignored){}return null;
                },r->securityComplete("邮箱修改成功，请重新登录"));
            });
        }).setTag("security_submit");
    }
    private void orders(){
        JSONObject state=AccountClient.state(this);
        if(accountOwner(state).isEmpty()){form("login");return;}
        enterList("orders","我的订单",state);
        LinearLayout list=currentList;String owner=listOwner;
        orderTimeline=new OrderTimeline(this,list,row->orderCard(list,owner,row),row->!orderHidden(owner,row.optString("id")),rows->orderRows=rows,orderSavedState);orderSavedState=null;
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        if(visible)refreshCurrentList();
    }
    private void renderOrders(LinearLayout list,String owner,JSONArray rows){orderRows=rows;if(orderTimeline!=null)orderTimeline.replace(rows);}
    private View orderCard(LinearLayout list,String owner,JSONObject order){
        String orderId=order.optString("id");
            ThemePalette palette=ThemePalette.current();boolean large=getResources().getConfiguration().fontScale>1.3f;
            LinearLayout tile=card();tile.setTag("order_card_"+orderId);tile.setPadding(dp(18),dp(16),dp(18),dp(12));tile.setBackground(GlassStyle.surface(this,20,GlassStyle.NORMAL));GlassStyle.softShadow(tile,4);
            LinearLayout heading=horizontal();if(large)heading.setOrientation(LinearLayout.VERTICAL);heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView title=label(orderProduct(order),17,palette.text,true);title.setTag("order_title_"+orderId);title.setMaxLines(2);LinearLayout.LayoutParams titleParams=new LinearLayout.LayoutParams(large?-1:0,-2,large?0:1);if(!large)titleParams.setMarginEnd(dp(10));heading.addView(title,titleParams);
            TextView badge=label(orderBadge(order),11,orderBadgeInk(order),false);badge.setTag("order_status_"+orderId);badge.setGravity(Gravity.CENTER);badge.setPadding(dp(9),dp(4),dp(9),dp(4));badge.setMinHeight(dp(24));badge.setBackground(GlassStyle.pill(this,orderBadgeInk(order)));LinearLayout.LayoutParams badgeParams=new LinearLayout.LayoutParams(-2,-2);if(large)badgeParams.topMargin=dp(6);heading.addView(badge,badgeParams);tile.addView(heading);
            gap(tile,4);TextView duration=label(orderDuration(order),13,palette.text,false);duration.setTag("order_duration_"+orderId);tile.addView(duration);
            gap(tile,14);TextView amount=label(isActivation(order)?"卡密兑换":money(order.optInt("amount")),23,palette.text,true);amount.setTag("order_amount_"+orderId);amount.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);amount.setFontFeatureSettings("tnum");tile.addView(amount,new LinearLayout.LayoutParams(-1,-2));gap(tile,12);
            View divider=new View(this);divider.setBackgroundColor(palette.line);tile.addView(divider,new LinearLayout.LayoutParams(-1,dp(.75f)));gap(tile,8);
            TextView metadata=label(orderMetadata(order),11,palette.muted,false);metadata.setTag("order_metadata_"+orderId);metadata.setPadding(0,dp(3),0,dp(3));tile.addView(metadata,new LinearLayout.LayoutParams(-1,-2));
            tile.setFocusable(true);tile.setContentDescription(orderProduct(order)+"，"+orderDuration(order)+"，"+(isActivation(order)?"卡密兑换":money(order.optInt("amount")))+"，"+orderBadge(order)+"。点击查看订单详情，长按删除本机记录");tile.setOnClickListener(v->showOrderDetails(list,owner,order));
            tile.setOnLongClickListener(v->{confirmDeleteOrder(list,owner,order);return true;});
        return tile;
    }
    private String hiddenOrderKey(String owner,String id){
        try{byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest((owner+"\0"+id).getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder key=new StringBuilder("hidden_");for(byte value:hash)key.append(String.format(java.util.Locale.ROOT,"%02x",value&255));return key.toString();}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private boolean orderHidden(String owner,String id){return getSharedPreferences("order_visibility",MODE_PRIVATE).getBoolean(hiddenOrderKey(owner,id),false);}
    private void confirmDeleteOrder(LinearLayout list,String owner,JSONObject order){
        if(busy||isRefreshing()||!ownsList(list,owner))return;String id=order.optString("id");if(id.isEmpty()||orderHidden(owner,id))return;
        AlertDialog dialog=new PaletteDialogBuilder(this).setTitle("删除订单？").setMessage("订单号："+id+"\n\n删除后，此订单将不再显示在本机当前账号的列表中，会员权益与后台记录保留。").setNegativeButton("取消",null).setPositiveButton("删除",(d,w)->{
            if(isFinishing()||isDestroyed()||!ownsList(list,owner))return;
            if(busy||isRefreshing()){android.widget.Toast.makeText(this,"订单正在刷新或处理，请稍后再试",android.widget.Toast.LENGTH_SHORT).show();return;}
            async(ownedWork(owner,()->{
                android.content.SharedPreferences prefs=getSharedPreferences("order_visibility",MODE_PRIVATE);String key=hiddenOrderKey(owner,id);
                if(!prefs.edit().putBoolean(key,true).commit()){prefs.edit().remove(key).apply();throw new java.io.IOException("删除未保存，请重试");}return true;
            }),saved->{if(Boolean.TRUE.equals(saved)&&ownsList(list,owner)){renderOrders(list,owner,orderRows);android.widget.Toast.makeText(this,"订单记录已删除",android.widget.Toast.LENGTH_SHORT).show();}});
        }).create();dialog.setOnShowListener(d->{PaletteDialogBuilder.style(dialog);PaletteDialogBuilder.destructive(dialog);});dialog.show();
    }
    private boolean isActivation(JSONObject order){return "activation".equals(order.optString("type"))||"activation".equals(order.optString("channel"));}
    private long orderDays(JSONObject order){long seconds=order.optLong("seconds",0);return seconds>0?seconds/86400+(seconds%86400>0?1:0):0;}
    private String orderProduct(JSONObject order){long days=orderDays(order);String name=days==30?"月度会员":days==90?"季度会员":days==180?"半年会员":days==365?"年度会员":"会员套餐";return (order.optInt("tier")==2?"SVIP":"VIP")+" "+name;}
    private String orderDuration(JSONObject order){long days=orderDays(order);return days>0?"· "+days+"天":"· 时长待同步";}
    private String orderBadge(JSONObject order){
        if(isActivation(order))return "兑换成功";
        String refund=order.optString("refund_status"),status=order.optString("status");
        if(refund.equals("processing")||refund.equals("unknown")||status.equals("refund_review"))return "退款待核验";
        if(refund.equals("requested"))return "退款待审核";
        if(status.equals("paid"))return order.optInt("issued")==1?"已生效":"开通中";
        if(status.equals("closed"))return "已关闭";if(status.equals("refunded"))return "已退款";if(status.equals("unknown"))return "待核实";return "待支付";
    }
    private int orderBadgeInk(JSONObject order){String label=orderBadge(order);ThemePalette p=ThemePalette.current();if(label.equals("已生效")||label.equals("兑换成功"))return p.dark?0xFF5ADCC1:0xFF289E89;if(label.startsWith("退款"))return p.dark?0xFFFFABBA:0xFFB4677B;if(label.equals("待支付")||label.equals("待核实")||label.equals("开通中"))return p.dark?0xFFF1CC7A:0xFFAA7A20;return p.muted;}
    private String orderMetadata(JSONObject order){
        double created=order.optDouble("created_at",0);String time="时间待同步";
        if(created>0&&Double.isFinite(created)&&created<Long.MAX_VALUE/1000d){java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.CHINA);format.setTimeZone(java.util.TimeZone.getTimeZone("Asia/Shanghai"));time=format.format(new java.util.Date((long)(created*1000)));}
        String channel=order.optString("channel"),payment=isActivation(order)?"卡密兑换":channel.equals("alipay")?"支付宝":channel.equals("wechat")?"微信支付":"支付方式待同步";return time+" · "+payment;
    }
    private void showOrderDetails(LinearLayout list,String owner,JSONObject order){
        if(busy||isRefreshing()||!ownsList(list,owner))return;String path="/api/customer/orders/"+order.optString("id"),status=order.optString("status");
        TextView details=label(orderProduct(order)+"\n"+orderDuration(order)+"\n"+(isActivation(order)?"兑换方式：卡密兑换":"实付："+money(order.optInt("amount")))+"\n状态："+orderBadge(order)+"\n"+orderMetadata(order)+"\n订单号："+order.optString("id"),14,ThemePalette.current().text,false);details.setTextIsSelectable(true);details.setPadding(0,0,0,0);
        PaletteDialogBuilder dialog=new PaletteDialogBuilder(this);dialog.setTitle("订单详情");dialog.setView(details);dialog.setNegativeButton("返回",null);dialog.show();
    }
}
