package cn.xiaoduola.gameboost;
import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={HeaderTransitionUiTest.Paths.class,ReturnFeedbackUiTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeNavigationUiTest {
 private android.content.Context context;
 @Before public void reset()throws Exception{context=RuntimeEnvironment.getApplication();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReturnFeedbackUiTest.Store.value=new JSONObject();}
 @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
 private void seed()throws Exception{ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","navigation@example.com")).put("account_device_id","local").put("account_profile",new JSONObject().put("profile",new JSONObject().put("nickname","测试玩家")).put("devices",new JSONArray().put(new JSONObject().put("id","local").put("name","测试设备").put("enabled",1)))));}
 private TextView text(View root,String label){if(root instanceof TextView t&&label.contentEquals(t.getText()))return t;if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView t=text(g.getChildAt(i),label);if(t!=null)return t;}return null;}
 private void clickRow(View root,String label){View v=text(root,label);assertNotNull(label,v);while(v!=null&&!v.isClickable())v=(View)v.getParent();assertNotNull(label,v);v.performClick();}
 private void layout(View v){v.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,393,852);}
 private Intent next(AccountActivity parent,String page){Intent n=shadowOf(parent).getNextStartedActivity();assertNotNull(page,n);assertEquals(AccountActivity.class.getName(),n.getComponent().getClassName());assertEquals(page,n.getStringExtra("page"));return n;}
 @Test public void allSettingsSubpagesOpenRealWindowsAndKeepTheParentScroll()throws Exception{
  seed();for(String[] pair:new String[][]{{"启动设置","startup"},{"设备与连接修复","recovery"},{"修改密码","password"}}){
   try(var parent=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","settings")).create().start().visible()){
    AccountActivity a=parent.get();assertNull(text(a.root,"修改邮箱"));View original=a.root;layout(a.getWindow().getDecorView());ScrollView scroll=(ScrollView)a.content.getParent();scroll.scrollTo(0,85);int at=scroll.getScrollY();clickRow(a.root,pair[0]);Intent n=next(a,pair[1]);assertSame(original,a.root);assertEquals(at,scroll.getScrollY());assertFalse(((PageTransitionHost)a.getWindow().getDecorView().findViewWithTag("client_page_host")).isTransitioning());
    try(var child=Robolectric.buildActivity(AccountActivity.class,n).create().start().visible()){
     AccountActivity page=child.get();assertNotNull(text(page.root,pair[0]));assertEquals(-1,shadowOf(page).getPendingTransitionEnterAnimationResourceId());page.root.findViewWithTag("floating_back").performClick();assertTrue(page.isFinishing());assertEquals(-1,shadowOf(page).getPendingTransitionExitAnimationResourceId());
    }
    assertEquals(at,scroll.getScrollY());
    if("password".equals(pair[1])){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());parent.resume();assertNotNull(text(a.root,"登录后管理账号"));assertNull(text(a.root,"修改邮箱"));}
   }
  }
 }
 @Test public void authWindowsPassOnlyEmailAndLeavePasswordInTheOriginalWindow(){
  try(var parent=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","login")).create().start().visible()){
   AccountActivity a=parent.get();EditText email=a.content.findViewWithTag("auth_email");email.setText("draft@example.com");View original=a.root;
   for(String[] pair:new String[][]{{"立即注册","register"},{"忘记密码","reset"}}){clickRow(a.root,pair[0]);Intent n=next(a,pair[1]);assertEquals("draft@example.com",n.getStringExtra("auth_email"));for(String key:n.getExtras().keySet())assertFalse(key.matches(".*(password|token|challenge|code).*"));assertSame(original,a.root);
    try(var child=Robolectric.buildActivity(AccountActivity.class,n).create().start().visible()){assertEquals("draft@example.com",((EditText)child.get().content.findViewWithTag("auth_email")).getText().toString());child.get().onBackPressed();assertTrue(child.get().isFinishing());}
   }
  }
 }
 @Test public void successfulChildRegistrationClosesAuthAncestorsWithoutOpeningProfileEditor()throws Exception{
  try(var parent=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","profile")).create().start().visible()){
   AccountActivity a=parent.get();clickRow(a.root,"立即注册");Intent n=next(a,"register");try(var child=Robolectric.buildActivity(AccountActivity.class,n).create().start().visible()){
    seed();ReflectionHelpers.callInstanceMethod(child.get(),"authenticationComplete");assertTrue(child.get().isFinishing());assertEquals(Activity.RESULT_OK,shadowOf(child.get()).getResultCode());a.onActivityResult(42,Activity.RESULT_OK,null);assertTrue(a.isFinishing());assertNull(ReflectionHelpers.getField(a,"nicknameInput"));
   }
  }
 }
 @Test public void returnToLoginUnwindsNestedAuthWindowsAndKeepsOriginalInputs(){
  try(var login=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","login")).create().start().visible()){
   AccountActivity a=login.get();EditText email=a.content.findViewWithTag("auth_email");email.setText("draft@example.com");clickRow(a.root,"忘记密码");Intent reset=next(a,"reset");
   try(var recovery=Robolectric.buildActivity(AccountActivity.class,reset).create().start().visible()){
    AccountActivity r=recovery.get();clickRow(r.root,"立即注册");try(var registration=Robolectric.buildActivity(AccountActivity.class,next(r,"register")).create().start().visible()){
     clickRow(registration.get().root,"返回登录");assertTrue(registration.get().isFinishing());assertEquals(Activity.RESULT_FIRST_USER,shadowOf(registration.get()).getResultCode());
     Intent notice=new Intent().putExtra("auth_notice","密码已重置，请重新登录");r.onActivityResult(42,Activity.RESULT_FIRST_USER,notice);assertTrue(r.isFinishing());a.onActivityResult(42,Activity.RESULT_FIRST_USER,notice);assertFalse(a.isFinishing());assertSame(email,a.content.findViewWithTag("auth_email"));assertEquals("draft@example.com",email.getText().toString());assertTrue(((TextView)a.content.findViewWithTag("auth_notice")).getText().toString().contains("密码已重置"));
    }
   }
  }
 }
 @Test public void deviceNameUsesAnIdOnlyWindowAndRejectsAnAccountChange()throws Exception{
  seed();try(var parent=Robolectric.buildActivity(AccountActivity.class,new Intent(context,AccountActivity.class).putExtra("page","devices")).create().start().visible()){
   AccountActivity a=parent.get();View tile=a.content.findViewWithTag("device_tile_local");assertNotNull(tile);tile.performClick();Intent n=shadowOf(a).getNextStartedActivity();assertEquals(DeviceNameActivity.class.getName(),n.getComponent().getClassName());assertEquals("local",n.getStringExtra("device_id"));assertFalse(n.hasExtra("account_profile"));assertFalse(n.hasExtra("devices"));
   Bundle saved=new Bundle();try(var detail=Robolectric.buildActivity(DeviceNameActivity.class,n).create().start().visible()){
    assertNotNull(text(detail.get().root,"修改设备名称"));detail.saveInstanceState(saved);
   }
   try(var restored=Robolectric.buildActivity(DeviceNameActivity.class,n).create(saved).start().visible()){
    assertNotNull(text(restored.get().root,"修改设备名称"));ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));restored.resume();assertTrue(restored.get().isFinishing());
   }
  }
 }
 @Test public void reauthenticationAfterSecurityChangesReturnsToTheOriginalParent()throws Exception{
  for(String page:new String[]{"password","email","recovery","device"}){
   seed();Intent n=new Intent(context,AccountActivity.class).putExtra("page",page).putExtra("navigation_child",true).putExtra("device_id","local").putExtra("device_owner","navigation@example.com");
   try(var child=Robolectric.buildActivity(AccountActivity.class,n).create().start().visible()){
    ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.callInstanceMethod(child.get(),"form",ReflectionHelpers.ClassParameter.from(String.class,"login"));seed();ReflectionHelpers.callInstanceMethod(child.get(),"authenticationComplete");assertTrue(child.get().isFinishing());assertEquals(Activity.RESULT_OK,shadowOf(child.get()).getResultCode());assertNull(ReflectionHelpers.getField(child.get(),"nicknameInput"));
   }
  }
 }
 @Test public void legacyAppearanceAndRestoredAboutAlsoUseNativeWindows(){
  try(var main=Robolectric.buildActivity(MainActivity.class,new Intent(context,MainActivity.class).putExtra("page","appearance")).create().start().visible()){
   Intent n=shadowOf(main.get()).getNextStartedActivity();assertEquals(AccountActivity.class.getName(),n.getComponent().getClassName());assertEquals("settings",n.getStringExtra("page"));
  }
  Bundle saved=new Bundle();saved.putString("uiRevision","games-v1");saved.putInt("tab",3);saved.putInt("myPage",2);
  try(var main=Robolectric.buildActivity(MainActivity.class).create(saved).start().visible()){
   Intent n=shadowOf(main.get()).getNextStartedActivity();assertEquals(AboutActivity.class.getName(),n.getComponent().getClassName());assertEquals(0,(int)ReflectionHelpers.getField(main.get(),"myPage"));
  }
 }
 @Test public void aboutUsesAnUnexportedActivityAndNativeFinish()throws Exception{
  var info=context.getPackageManager().getActivityInfo(new ComponentName(context,AboutActivity.class),0);assertFalse(info.exported);
  try(var main=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
   View decor=main.get().getWindow().getDecorView();decor.findViewWithTag("nav_3").performClick();decor.findViewWithTag("profile_menu_3").performClick();Intent n=shadowOf(main.get()).getNextStartedActivity();assertEquals(AboutActivity.class.getName(),n.getComponent().getClassName());
   try(var about=Robolectric.buildActivity(AboutActivity.class,n).create().start().visible()){
    assertNotNull(text(about.get().root,"检查更新"));assertNotNull(text(about.get().root,"v"+BuildConfig.VERSION_NAME));assertNull(about.get().root.findViewWithTag("account_bottom_nav"));about.get().onBackPressed();assertTrue(about.get().isFinishing());assertEquals(-1,shadowOf(about.get()).getPendingTransitionExitAnimationResourceId());
   }
  }
 }
}

