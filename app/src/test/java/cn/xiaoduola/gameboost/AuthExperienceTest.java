package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.EditText;
import android.content.res.Configuration;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AuthExperienceTest {
    private TextView find(View v,String value){if(v instanceof TextView&&((TextView)v).getText().toString().equals(value))return(TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView match=find(((ViewGroup)v).getChildAt(i),value);if(match!=null)return match;}return null;}
    private void render(View decor,String name,int width)throws Exception{
        decor.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));decor.layout(0,0,width,852);decor.setAlpha(1);
        String output=System.getProperty("gb.qa.output");if(output!=null){Bitmap image=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);NativeRender.draw(decor,new Canvas(image));try(FileOutputStream stream=new FileOutputStream(new File(output,"phase3-"+name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();}
    }
    private final java.util.List<org.robolectric.android.controller.ActivityController<AccountActivity>> navigationWindows=new java.util.ArrayList<>();
    private AccountActivity follow(AccountActivity parent){android.content.Intent next=org.robolectric.Shadows.shadowOf(parent).getNextStartedActivity();assertNotNull(next);var child=Robolectric.buildActivity(AccountActivity.class,next).create().start().visible();navigationWindows.add(child);return child.get();}
    @Before public void setup()throws Exception{Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=1f;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("last_login_email","remember@example.com"));}
    @After public void restore(){for(int i=navigationWindows.size()-1;i>=0;i--)navigationWindows.get(i).close();navigationWindows.clear();ThemePalette.select(RuntimeEnvironment.getApplication(),"default",false);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    @Test public void shortUnicodePasswordsAreRejectedWithoutStartingLoginOrChangingFieldContents()throws Exception{
        try(var c=Robolectric.buildActivity(AccountActivity.class).create().start()){
            View root=c.get().getWindow().getDecorView();android.widget.CheckBox agreement=findCheckBox(root);assertNotNull(agreement);agreement.setChecked(true);
            EditText password=root.findViewWithTag("auth_password");assertNotNull(password);
            for(String value:new String[]{"123","😀😃"}){password.setText(value);find(root,"登录").performClick();assertFalse(c.get().busy);assertEquals(value,password.getText().toString());assertEquals("密码至少需要 4 个字符",((TextView)root.findViewWithTag("auth_notice")).getText().toString());}
            password.setText(" 四! ");assertEquals(" 四! ",password.getText().toString());
        }
    }
    private android.widget.CheckBox findCheckBox(View root){if(root instanceof android.widget.CheckBox box)return box;if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++){android.widget.CheckBox found=findCheckBox(group.getChildAt(i));if(found!=null)return found;}return null;}
    @Test public void fourThemesRenderPasswordCodeRegistrationResetAtNarrowWidth()throws Exception{
        for(ThemePalette p:ThemePalette.ALL){
            ThemePalette.select(RuntimeEnvironment.getApplication(),p.id,false);RuntimeEnvironment.setQualifiers("w360dp-h852dp-mdpi");
            try(var c=Robolectric.buildActivity(AccountActivity.class).create().start()){
                View decor=c.get().getWindow().getDecorView();render(decor,p.id+"-login",360);EditText email=decor.findViewWithTag("auth_email");assertEquals("remember@example.com",email.getText().toString());assertFalse(email.isSaveEnabled());
                find(decor,"验证码登录").performClick();render(decor,p.id+"-code-login",360);assertNotNull(find(decor,"发送验证码"));assertNull(find(decor,"密码（至少 4 个字符）"));
                find(decor,"立即注册").performClick();AccountActivity registration=follow(c.get());decor=registration.getWindow().getDecorView();render(decor,p.id+"-register",360);assertNotNull(find(decor,"注册并登录"));
                find(decor,"忘记密码").performClick();decor=follow(registration).getWindow().getDecorView();render(decor,p.id+"-reset",360);assertNotNull(find(decor,"重置密码"));
            }
        }
    }
    @Test public void largeFontLoginKeepsInputWithinCardAndAccountEmailSurvivesSwitch()throws Exception{
        RuntimeEnvironment.setQualifiers("w320dp-h852dp-mdpi");Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=2f;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);
        try(var c=Robolectric.buildActivity(AccountActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();render(decor,"large-login",320);EditText email=decor.findViewWithTag("auth_email");assertTrue(email.getWidth()>100);assertTrue(email.getWidth()<320);email.setText("draft@example.com");find(decor,"验证码登录").performClick();assertEquals("draft@example.com",((EditText)decor.findViewWithTag("auth_email")).getText().toString());render(decor,"large-code-login",320);
        }
    }
    @Test public void redeemDialogUsesCurrentThemeAndNoSavedCode()throws Exception{
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","fixture@example.com")));
        try(var c=Robolectric.buildActivity(MembershipActivity.class).create().start()){
            MotionDialog dialog=RedeemDialog.show(c.get(),()->{});View decor=dialog.getWindow().getDecorView();render(decor,"redeem",360);EditText code=decor.findViewWithTag("redeem_input");assertFalse(code.isSaveEnabled());assertNotNull(decor.findViewWithTag("redeem_handle"));assertNotNull(find(decor,"立即兑换"));dialog.dismissImmediately();
        }
    }
    @Test public void formRecreationKeepsModeEmailAndChallengeWithoutPasswordOrCode()throws Exception{
        android.os.Bundle saved=new android.os.Bundle();
        try(var c=Robolectric.buildActivity(AccountActivity.class).create().start()){
            View decor=c.get().getWindow().getDecorView();find(decor,"验证码登录").performClick();((EditText)decor.findViewWithTag("auth_email")).setText("draft@example.com");
            ReflectionHelpers.setField(c.get(),"challenge","a".repeat(32));ReflectionHelpers.setField(c.get(),"challengeEmail","draft@example.com");c.get().onSaveInstanceState(saved);
        }
        assertFalse(saved.toString().contains("password"));
        try(var c=Robolectric.buildActivity(AccountActivity.class).create(saved).start()){
            View decor=c.get().getWindow().getDecorView();assertNotNull(find(decor,"发送验证码"));assertNull(find(decor,"密码（至少 4 个字符）"));assertEquals("draft@example.com",((EditText)decor.findViewWithTag("auth_email")).getText().toString());assertEquals("a".repeat(32),ReflectionHelpers.getField(c.get(),"challenge"));
        }
    }
}
