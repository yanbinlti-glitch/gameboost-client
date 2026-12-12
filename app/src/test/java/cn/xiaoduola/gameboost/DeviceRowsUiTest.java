package cn.xiaoduola.gameboost;
import android.app.*;
import android.animation.ValueAnimator;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={DeviceRowsUiTest.Paths.class,ReturnFeedbackUiTest.Store.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DeviceRowsUiTest {
 private static final String LOCAL="a".repeat(32),OTHER="b".repeat(32),OWNER="devices@example.com";
 private static JSONObject profile,lastPayload;private static boolean failRename;
 private static final AtomicInteger renames=new AtomicInteger(),deletes=new AtomicInteger();
 @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {
  @Implementation public static HttpURLConnection direct(Context c,URL url){return new HttpURLConnection(url){
   ByteArrayOutputStream body=new ByteArrayOutputStream();String response="{}";int status=200;
   @Override public OutputStream getOutputStream(){return body;}
   @Override public int getResponseCode()throws IOException{try{
    if(url.getPath().endsWith("/name")){renames.incrementAndGet();lastPayload=new JSONObject(body.toString(StandardCharsets.UTF_8));if(failRename)throw new IOException("fixture timeout");String id=url.getPath().contains(LOCAL)?LOCAL:OTHER;JSONObject d=device(id);Object custom=lastPayload.get("custom_name");d.put("custom_name",custom);d.put("name",custom==JSONObject.NULL?d.optString("model"):custom);response=new JSONObject().put("device",new JSONObject(d.toString())).toString();}
    else if(url.getPath().endsWith("/revoke")){deletes.incrementAndGet();device(OTHER).put("enabled",0);}
    else if(url.getPath().endsWith("/me"))response=profile.toString();
    return status;
   }catch(IOException e){throw e;}catch(Exception e){throw new IOException(e);}}
   @Override public InputStream getInputStream(){return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));}
   @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
  };}
 }
 private static JSONObject device(String id)throws Exception{JSONArray rows=profile.getJSONArray("devices");for(int i=0;i<rows.length();i++)if(id.equals(rows.getJSONObject(i).getString("id")))return rows.getJSONObject(i);throw new IllegalArgumentException(id);}
 @Before public void reset()throws Exception{
  RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");Configuration c=RuntimeEnvironment.getApplication().getResources().getConfiguration();c.fontScale=1;RuntimeEnvironment.getApplication().getResources().updateConfiguration(c,null);ThemePalette.appearance(RuntimeEnvironment.getApplication(),"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);renames.set(0);deletes.set(0);failRename=false;lastPayload=null;
  profile=new JSONObject().put("max_devices",3).put("devices",new JSONArray().put(new JSONObject().put("id",LOCAL).put("name","Xiaomi 14 Pro").put("model","Xiaomi 14 Pro").put("enabled",1)).put(new JSONObject().put("id",OTHER).put("name","iPhone 15").put("model","iPhone 15").put("custom_name","iPhone 15").put("enabled",1).put("last_seen",System.currentTimeMillis()/1000d-86400)));
  ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",OWNER).put("access_token","fixture-token")).put("account_device_id",LOCAL).put("account_profile",new JSONObject(profile.toString())));ReturnFeedbackUiTest.Store.value=new JSONObject();
 }
 @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
 private Intent listIntent(){return new Intent(RuntimeEnvironment.getApplication(),AccountActivity.class).putExtra("page","devices");}
 private Intent nameIntent(String id){return new Intent(RuntimeEnvironment.getApplication(),DeviceNameActivity.class).putExtra("device_id",id).putExtra("local_id",LOCAL).putExtra("device_owner",OWNER);}
 private void layout(View v,int width){v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));v.layout(0,0,width,852);}
 private void drain(ClientActivity a)throws Exception{shadowOf(Looper.getMainLooper()).idle();a.worker.submit(()->{}).get(5,TimeUnit.SECONDS);shadowOf(Looper.getMainLooper()).idle();}
 private void capture(View page,String name,int width,AlertDialog dialog)throws Exception{
  layout(page,width);String dir=System.getProperty("gb.qa.output");if(dir==null)return;Bitmap image=Bitmap.createBitmap(width,852,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(image);NativeRender.draw(page,c);
  if(dialog!=null){c.drawColor(0x66000000);View modal=dialog.getWindow().getDecorView();modal.measure(View.MeasureSpec.makeMeasureSpec(width-48,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.AT_MOST));modal.layout(0,0,width-48,modal.getMeasuredHeight());c.save();c.translate(24,(852-modal.getHeight())/2f);NativeRender.draw(modal,c);c.restore();}
  try(FileOutputStream stream=new FileOutputStream(new File(dir,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}image.recycle();
 }
 @Test public void rowsAreCompactAndDeleteHasItsOwnHitTargetWithoutOpeningRename()throws Exception{
  try(var parent=Robolectric.buildActivity(AccountActivity.class,listIntent()).create().start().visible()){
   View root=parent.get().getWindow().getDecorView();layout(root,393);assertNull(root.findViewWithTag("account_bottom_nav"));View local=root.findViewWithTag("device_tile_"+LOCAL),remote=root.findViewWithTag("device_tile_"+OTHER);assertNotNull(local);assertNotNull(remote);assertEquals(64,local.getHeight());assertEquals(64,remote.getHeight());assertNull(root.findViewWithTag("device_delete_"+LOCAL));assertNotNull(root.findViewWithTag("device_status_"+LOCAL));root.findViewWithTag("device_delete_"+OTHER).performClick();assertNull(shadowOf(parent.get()).getNextStartedActivity());AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertTrue(dialog.isShowing());assertEquals("删除设备？",shadowOf(dialog).getTitle());assertTrue(shadowOf(dialog).getMessage().toString().contains("加速授权"));assertEquals(0,deletes.get());dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();assertEquals(0,deletes.get());assertEquals(LOCAL,AccountClient.state(parent.get()).getString("account_device_id"));
  }
 }
 @Test public void clickingEitherRowOpensTheFocusedNameEditorWithoutPassingADeviceProfile(){
  for(String id:new String[]{LOCAL,OTHER})try(var parent=Robolectric.buildActivity(AccountActivity.class,listIntent()).create().start().visible()){
   parent.get().root.findViewWithTag("device_tile_"+id).performClick();Intent n=shadowOf(parent.get()).getNextStartedActivity();assertEquals(DeviceNameActivity.class.getName(),n.getComponent().getClassName());assertEquals(id,n.getStringExtra("device_id"));assertFalse(n.hasExtra("account_profile"));assertEquals(-1,shadowOf(parent.get()).getPendingTransitionEnterAnimationResourceId());
  }
 }
 @Test public void renameAndRestoreUseTheExistingEndpointAndRetainDeviceIdentity()throws Exception{
  try(var editor=Robolectric.buildActivity(DeviceNameActivity.class,nameIntent(OTHER)).create().start().visible()){
   EditText field=editor.get().root.findViewWithTag("device_name_input");field.setText("我的备用机");editor.get().root.findViewWithTag("device_name_save").performClick();assertTrue(editor.get().busy);editor.get().onBackPressed();assertFalse(editor.get().isFinishing());drain(editor.get());assertTrue(editor.get().isFinishing());assertEquals(Activity.RESULT_OK,shadowOf(editor.get()).getResultCode());assertEquals(1,renames.get());assertEquals("我的备用机",lastPayload.getString("custom_name"));assertEquals(LOCAL,AccountClient.state(editor.get()).getString("account_device_id"));
  }
  try(var editor=Robolectric.buildActivity(DeviceNameActivity.class,nameIntent(OTHER)).create().start().visible()){
   editor.get().root.findViewWithTag("device_name_restore").performClick();drain(editor.get());assertTrue(editor.get().isFinishing());assertTrue(lastPayload.isNull("custom_name"));assertEquals(2,renames.get());assertEquals("iPhone 15",device(OTHER).getString("name"));
  }
 }
 @Test public void invalidNamesAndNetworkFailureKeepTheEditorAndAccountIntact()throws Exception{
  try(var editor=Robolectric.buildActivity(DeviceNameActivity.class,nameIntent(LOCAL)).create().start().visible()){
   DeviceNameActivity a=editor.get();EditText field=a.root.findViewWithTag("device_name_input");field.setText("   ");a.root.findViewWithTag("device_name_save").performClick();assertNotNull(field.getError());assertEquals(0,renames.get());field.setText("名".repeat(61));a.root.findViewWithTag("device_name_save").performClick();assertEquals(0,renames.get());field.setText("需要保留的草稿");failRename=true;a.root.findViewWithTag("device_name_save").performClick();drain(a);assertFalse(a.isFinishing());assertTrue(field.isEnabled());assertEquals("需要保留的草稿",field.getText().toString());assertTrue(a.root.findViewWithTag("device_name_save").isEnabled());assertTrue(AccountClient.logged(a));assertEquals(LOCAL,AccountClient.state(a).getString("account_device_id"));
  }
 }
 @Test public void confirmedDeletionRefreshesTheRowsAndStaleConfirmationCannotTouchAnotherAccount()throws Exception{
  try(var parent=Robolectric.buildActivity(AccountActivity.class,listIntent()).create().start().visible()){
   AccountActivity a=parent.get();a.root.findViewWithTag("device_delete_"+OTHER).performClick();AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();drain(a);assertEquals(1,deletes.get());assertNull(a.root.findViewWithTag("device_tile_"+OTHER));assertNotNull(a.root.findViewWithTag("device_tile_"+LOCAL));assertEquals(LOCAL,AccountClient.state(a).getString("account_device_id"));
  }
  reset();try(var parent=Robolectric.buildActivity(AccountActivity.class,listIntent()).create().start().visible()){
   AccountActivity a=parent.get();a.root.findViewWithTag("device_delete_"+OTHER).performClick();AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","other@example.com")));dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();shadowOf(Looper.getMainLooper()).idle();assertEquals(0,deletes.get());
  }
 }
 @Test public void bothAppearancesAndLargeFontKeepRowsAlignedAndRenderTheRequestedStates()throws Exception{
  for(String mode:new String[]{"light","dark"})for(int width:new int[]{393,320}){
   RuntimeEnvironment.setQualifiers("w"+width+"dp-h852dp-mdpi");Configuration config=RuntimeEnvironment.getApplication().getResources().getConfiguration();config.fontScale=width==320?2:1;RuntimeEnvironment.getApplication().getResources().updateConfiguration(config,null);ThemePalette.appearance(RuntimeEnvironment.getApplication(),mode);
   try(var parent=Robolectric.buildActivity(AccountActivity.class,listIntent()).create().start().visible()){
    AccountActivity a=parent.get();View decor=a.getWindow().getDecorView();layout(decor,width);for(String id:new String[]{LOCAL,OTHER}){ViewGroup row=decor.findViewWithTag("device_tile_"+id);assertTrue(row.getChildAt(1).getRight()<=row.getChildAt(2).getLeft());assertTrue(row.getHeight()>=64);assertFalse(((TextView)row.getChildAt(1)).getIncludeFontPadding());}
    capture(decor,"device-"+mode+"-list"+(width==393?"":"-large"),width,null);
    try(var editor=Robolectric.buildActivity(DeviceNameActivity.class,nameIntent(OTHER)).create().start().visible()){capture(editor.get().getWindow().getDecorView(),"device-"+mode+"-rename"+(width==393?"":"-large"),width,null);}
    decor.findViewWithTag("device_delete_"+OTHER).performClick();AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();capture(decor,"device-"+mode+"-delete"+(width==393?"":"-large"),width,dialog);dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
   }
  }
 }
}

