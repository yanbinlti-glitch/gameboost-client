package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AvatarCropTest {
    private Context context;
    private final ArrayList<File> files = new ArrayList<>();
    @Before public void reset() throws Exception {
        context=RuntimeEnvironment.getApplication(); RuntimeEnvironment.setQualifiers("w393dp-h852dp-mdpi");
        context.getSharedPreferences("prototype",0).edit().clear().commit(); account("fixture@example.com");
        java.lang.reflect.Field paths=androidx.core.content.FileProvider.class.getDeclaredField("sCache");paths.setAccessible(true);((java.util.Map<?,?>)paths.get(null)).clear();
        ThemePalette.appearance(context,"light");
    }
    @After public void clean() { for(File file:files) SupportCapture.discard(context,file.getName()); }
    private void account(String email) throws Exception {
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email",email))
            .put("account_profile",new JSONObject().put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","bell"))));
    }
    private Intent profileIntent(){return new Intent(context,AccountActivity.class).putExtra("page","profile");}
    private TextView find(View view,String text){if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return (TextView)view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){TextView match=find(((ViewGroup)view).getChildAt(i),text);if(match!=null)return match;}return null;}
    private void layout(View view,int w,int h){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);}
    private Bitmap stripes(){Bitmap image=Bitmap.createBitmap(600,300,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);Paint paint=new Paint();int[] colors={Color.RED,Color.GREEN,Color.BLUE};for(int i=0;i<3;i++){paint.setColor(colors[i]);canvas.drawRect(i*200,0,(i+1)*200,300,paint);}return image;}
    private File photo() throws Exception {File file=SupportCapture.create(context);files.add(file);Bitmap image=stripes();try(FileOutputStream stream=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.JPEG,90,stream);}finally{image.recycle();}return file;}
    private void loaded(AvatarCropActivity activity) throws Exception {activity.worker.submit(()->{}).get();shadowOf(Looper.getMainLooper()).idle();layout(activity.getWindow().getDecorView(),393,852);}
    private Intent cropIntent(File file) throws Exception {return new Intent(context,AvatarCropActivity.class).setData(SupportCapture.uri(context,file.getName())).putExtra(AvatarCropActivity.OWNER,"fixture@example.com");}

    @Test public void modernAlbumUsesSinglePhotoGrantAndRetainsNickname() throws Exception {
        try(var host=Robolectric.buildActivity(AccountActivity.class,profileIntent()).setup()){
            AccountActivity activity=host.get();EditText nick=ReflectionHelpers.getField(activity,"nicknameInput");nick.setText("未保存的昵称");
            find(activity.getWindow().getDecorView(),"相册").performClick();Intent picker=shadowOf(activity).getNextStartedActivity();
            assertEquals(android.provider.MediaStore.ACTION_PICK_IMAGES,picker.getAction());assertEquals("image/*",picker.getType());
            assertTrue((picker.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);assertFalse(picker.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
            activity.onActivityResult(41,Activity.RESULT_CANCELED,null);assertEquals("未保存的昵称",nick.getText().toString());assertEquals("bell",ReflectionHelpers.getField(activity,"draftAvatar"));
        }
    }
    @Test public void olderAndroidUsesSystemDocumentPhotoGrant() throws Exception {
        // Exercise the API-level branch with the installed Android 35 test runtime.
        ReflectionHelpers.setStaticField(android.os.Build.VERSION.class,"SDK_INT",28);
        try(var host=Robolectric.buildActivity(AccountActivity.class,profileIntent()).setup()){
            find(host.get().getWindow().getDecorView(),"更换头像").performClick();Intent picker=shadowOf(host.get()).getNextStartedActivity();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.getAction());assertTrue(picker.getCategories().contains(Intent.CATEGORY_OPENABLE));assertEquals("image/*",picker.getType());
        } finally {ReflectionHelpers.setStaticField(android.os.Build.VERSION.class,"SDK_INT",35);}
    }
    @Test public void selectedPhotoOpensCropAndOnlyConfirmationChangesTheDraft() throws Exception {
        try(var host=Robolectric.buildActivity(AccountActivity.class,profileIntent()).setup()){
            AccountActivity activity=host.get();EditText nick=ReflectionHelpers.getField(activity,"nicknameInput");nick.setText("草稿昵称");
            find(activity.getWindow().getDecorView(),"相册").performClick();shadowOf(activity).getNextStartedActivity();
            Uri uri=SupportCapture.uri(context,photo().getName());activity.onActivityResult(41,Activity.RESULT_OK,new Intent().setData(uri));Intent crop=shadowOf(activity).getNextStartedActivity();
            assertEquals(AvatarCropActivity.class.getName(),crop.getComponent().getClassName());assertEquals(uri,crop.getData());assertEquals("bell",ReflectionHelpers.getField(activity,"draftAvatar"));
            Bundle state=new Bundle();host.saveInstanceState(state);
            activity.onActivityResult(44,Activity.RESULT_CANCELED,null);assertEquals("bell",ReflectionHelpers.getField(activity,"draftAvatar"));
            ReflectionHelpers.setField(activity,"cropOwner","fixture@example.com");
            Bitmap sample=stripes();String avatar;try{avatar=AvatarImage.encode(sample);}finally{sample.recycle();}
            Intent result=new Intent().putExtra(AvatarCropActivity.OWNER,"fixture@example.com").putExtra(AvatarCropActivity.AVATAR,avatar);
            activity.onActivityResult(44,Activity.RESULT_OK,result);assertEquals(avatar,ReflectionHelpers.getField(activity,"draftAvatar"));
            assertEquals("草稿昵称",((EditText)ReflectionHelpers.getField(activity,"nicknameInput")).getText().toString());
            assertEquals("bell",AccountProfile.avatar(activity));assertEquals("",activity.message.getText().toString());
        }
    }
    @Test public void lateCropCannotWriteIntoAnotherAccount() throws Exception {
        try(var host=Robolectric.buildActivity(AccountActivity.class,profileIntent()).setup()){
            AccountActivity activity=host.get();ReflectionHelpers.setField(activity,"cropOwner","fixture@example.com");account("other@example.com");
            activity.onActivityResult(44,Activity.RESULT_OK,new Intent().putExtra(AvatarCropActivity.OWNER,"fixture@example.com").putExtra(AvatarCropActivity.AVATAR,"data:image/jpeg;base64,AAAA"));
            assertEquals("bell",ReflectionHelpers.getField(activity,"draftAvatar"));assertNull(shadowOf(activity).getNextStartedActivity());
        }
    }
    @Test public void draggingAndZoomStayInsideImageAndExportTheSelectedArea() {
        Bitmap source=stripes();AvatarCropView view=new AvatarCropView(context,source,null);layout(view,400,500);
        Bitmap centered=view.cropped();assertEquals(Color.GREEN,centered.getPixel(96,96));centered.recycle();
        long now=android.os.SystemClock.uptimeMillis();view.onTouchEvent(MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,200,200,0));view.onTouchEvent(MotionEvent.obtain(now,now+10,MotionEvent.ACTION_MOVE,-1800,200,0));
        view.zoom(100,200,250);view.move(-10000,-10000);Bitmap moved=view.cropped();assertEquals(Color.BLUE,moved.getPixel(96,96));assertEquals(Color.BLUE,moved.getPixel(191,191));moved.recycle();
        view.zoom(.0001f,200,250);view.move(10000,10000);Bitmap left=view.cropped();assertEquals(Color.RED,left.getPixel(0,0));assertNotEquals(Color.BLACK,left.getPixel(191,191));left.recycle();source.recycle();
    }
    @Test public void restoredPositionKeepsSelectionAcrossWindowSizes() {
        Bitmap source=stripes();AvatarCropView first=new AvatarCropView(context,source,null);layout(first,393,600);first.zoom(2,196,300);first.move(-75,0);
        Bitmap before=first.cropped();AvatarCropView second=new AvatarCropView(context,source,first.position());layout(second,600,393);Bitmap after=second.cropped();
        assertEquals(before.getPixel(96,96),after.getPixel(96,96));assertEquals(before.getPixel(30,96),after.getPixel(30,96));before.recycle();after.recycle();source.recycle();
    }
    @Test public void photoOrientationIsCorrectedBeforeCroppingAndOutputIsBounded() throws Exception {
        File file=photo();ExifInterface exif=new ExifInterface(file.getPath());exif.setAttribute(ExifInterface.TAG_ORIENTATION,"6");exif.setAttribute(ExifInterface.TAG_MAKE,"avatar-fixture");exif.saveAttributes();
        Bitmap source=AvatarImage.read(context.getContentResolver(),SupportCapture.uri(context,file.getName()));assertEquals(300,source.getWidth());assertEquals(600,source.getHeight());
        AvatarCropView view=new AvatarCropView(context,source,null);layout(view,393,600);Bitmap crop=view.cropped();String encoded=AvatarImage.encode(crop);assertTrue(encoded.length()<=96*1024);
        byte[] jpeg=android.util.Base64.decode(encoded.substring(23),android.util.Base64.NO_WRAP);Bitmap decoded=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);assertEquals(192,decoded.getWidth());assertEquals(192,decoded.getHeight());ExifInterface outputExif=new ExifInterface(new java.io.ByteArrayInputStream(jpeg));assertNotEquals(6,outputExif.getAttributeInt(ExifInterface.TAG_ORIENTATION,1));assertNull(outputExif.getAttribute(ExifInterface.TAG_MAKE));decoded.recycle();crop.recycle();source.recycle();
    }
    @Test public void malformedAndOversizeImagesFailWithoutChangingAnAvatar() throws Exception {
        File file=photo();Files.write(file.toPath(),new byte[]{1,2,3});
        try{AvatarImage.read(context.getContentResolver(),SupportCapture.uri(context,file.getName()));fail();}catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("格式"));}
        try(var output=new java.io.RandomAccessFile(file,"rw")){output.setLength(10*1024*1024+1);}
        try{AvatarImage.read(context.getContentResolver(),SupportCapture.uri(context,file.getName()));fail();}catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("10MB"));}
        try{AvatarImage.read(context.getContentResolver(),Uri.parse("file:///invalid"));fail();}catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("相册"));}
        assertEquals("bell",AccountProfile.avatar(context));
    }
    @Test public void cropActivityConfirms192PixelAvatarAndCancelsCleanly() throws Exception {
        File file=photo();
        try(var host=Robolectric.buildActivity(AvatarCropActivity.class,cropIntent(file)).create().start().visible()){
            loaded(host.get());assertNotNull(host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_view"));
            Bitmap frame=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);NativeRender.draw(host.get().getWindow().getDecorView(),new Canvas(frame));assertNotEquals(Color.BLACK,frame.getPixel(200,20));frame.recycle();
            host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_confirm").performClick();assertEquals(Activity.RESULT_OK,shadowOf(host.get()).getResultCode());assertTrue(host.get().isFinishing());
            Intent result=shadowOf(host.get()).getResultIntent();assertEquals("fixture@example.com",result.getStringExtra(AvatarCropActivity.OWNER));assertTrue(result.getStringExtra(AvatarCropActivity.AVATAR).startsWith("data:image/jpeg;base64,"));assertEquals("bell",AccountProfile.avatar(context));
        }
        try(var host=Robolectric.buildActivity(AvatarCropActivity.class,cropIntent(file)).create().start().visible()){
            loaded(host.get());host.get().onBackPressed();assertEquals(Activity.RESULT_CANCELED,shadowOf(host.get()).getResultCode());
        }
    }
    @Test public void unavailablePhotoOffersReselectionWithoutReturningAnAvatar() throws Exception {
        File file=photo();Intent intent=cropIntent(file);Files.delete(file.toPath());
        try(var host=Robolectric.buildActivity(AvatarCropActivity.class,intent).create().start().visible()){
            loaded(host.get());TextView retry=host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_confirm");
            assertEquals("重新选择",retry.getText().toString());assertEquals("bell",AccountProfile.avatar(context));retry.performClick();
            assertEquals(AvatarCropActivity.SELECT_AGAIN,shadowOf(host.get()).getResultCode());assertNull(shadowOf(host.get()).getResultIntent().getStringExtra(AvatarCropActivity.AVATAR));
        }
    }
    @Test public void accountChangeAndRecreationDoNotApplyAnOldCrop() throws Exception {
        File file=photo();
        try(var host=Robolectric.buildActivity(AvatarCropActivity.class,cropIntent(file)).setup()){
            loaded(host.get());AvatarCropView before=host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_view");before.zoom(2,196,300);Bundle position=before.position();
            host.recreate();loaded(host.get());AvatarCropView restored=host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_view");assertEquals(position.getFloat("zoom"),restored.position().getFloat("zoom"),.001f);
            account("other@example.com");host.get().getWindow().getDecorView().findViewWithTag("avatar_crop_confirm").performClick();assertEquals(Activity.RESULT_CANCELED,shadowOf(host.get()).getResultCode());
        }
    }
}
