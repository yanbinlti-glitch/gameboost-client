package cn.xiaoduola.gameboost;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NotificationBrandTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();}
    private Notification notification(TunnelService service,String title,String message){return ReflectionHelpers.callInstanceMethod(service,"notification",ReflectionHelpers.ClassParameter.from(String.class,title),ReflectionHelpers.ClassParameter.from(String.class,message));}
    private Bitmap icon(Drawable drawable,int size){Bitmap image=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);drawable.setBounds(0,0,size,size);drawable.draw(new Canvas(image));return image;}
    private void write(Bitmap image,String name)throws Exception{String out=System.getProperty("gb.qa.output");if(out!=null)try(var stream=new FileOutputStream(new File(out,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}}
    @Test public void systemApplicationAndNotificationShareTheCurrentBlueIdentity()throws Exception{
        assertEquals(R.mipmap.ic_gameboost_brand,context.getApplicationInfo().icon);
        Drawable drawable=context.getDrawable(context.getApplicationInfo().icon);Bitmap image=icon(drawable,192);int blue=0,green=0;
        for(int y=0;y<192;y++)for(int x=0;x<192;x++){int color=image.getPixel(x,y);if(Color.alpha(color)>200&&Color.blue(color)>Color.red(color)+30&&Color.blue(color)>Color.green(color)+10)blue++;if(Color.alpha(color)>200&&Color.green(color)>Color.blue(color)+20&&Color.green(color)>Color.red(color)+20)green++;}
        assertTrue(blue>1500);assertEquals(0,green);write(image,"notification142-current-app-icon");image.recycle();
        Bitmap mask=icon(context.getDrawable(R.drawable.ic_stat_gameboost),96);int visible=0;assertEquals(0,Color.alpha(mask.getPixel(0,0)));
        for(int y=0;y<96;y++)for(int x=0;x<96;x++){int color=mask.getPixel(x,y);if(Color.alpha(color)>20){visible++;assertEquals(255,Color.red(color));assertEquals(255,Color.green(color));assertEquals(255,Color.blue(color));}}
        assertTrue(visible>700);mask.recycle();
    }
    @Test public void allNotificationStatesKeepTitleTrafficActionsAndFreshIconResources()throws Exception{
        var controller=Robolectric.buildService(TunnelService.class).create();try{
            TunnelService service=controller.get();ReflectionHelpers.setField(service,"generation",73L);
            for(String[] state:new String[][]{{"游戏加速 · 个人测试","正在连接"},{"印度尼西亚","689 B/s ↑    0 B/s ↓"},{"连接即将到期","请及时切换线路"}}){
                Notification n=notification(service,state[0],state[1]);assertEquals(state[0],n.extras.getCharSequence(Notification.EXTRA_TITLE));assertEquals(state[1],n.extras.getCharSequence(Notification.EXTRA_TEXT));assertEquals("tunnel",n.getChannelId());assertEquals(R.drawable.ic_stat_gameboost,n.getSmallIcon().getResId());assertNull(n.getLargeIcon());assertEquals(0xFF2B7BFF,n.color);assertTrue((n.flags&Notification.FLAG_ONGOING_EVENT)!=0);assertTrue((n.flags&Notification.FLAG_ONLY_ALERT_ONCE)!=0);assertEquals(1,n.actions.length);assertEquals("停止连接",n.actions[0].title);
                Intent stop=Shadows.shadowOf(n.actions[0].actionIntent).getSavedIntent();assertEquals(TunnelService.STOP,stop.getAction());assertEquals(73L,stop.getLongExtra("generation",0));assertEquals("gameboost://stop/73",stop.getDataString());assertEquals(MainActivity.class.getName(),Shadows.shadowOf(n.contentIntent).getSavedIntent().getComponent().getClassName());
            }
        }finally{controller.destroy();}
    }
    @Test public void nativeSystemTemplateRendersCurrentBrandInPortraitAndLandscape()throws Exception{
        var controller=Robolectric.buildService(TunnelService.class).create();try{
            TunnelService service=controller.get();Notification n=notification(service,"印度尼西亚","689 B/s ↑    0 B/s ↓");
            for(int width:new int[]{393,720}){
                android.widget.RemoteViews template=Notification.Builder.recoverBuilder(service,n).createContentView();View view=template.apply(service,new FrameLayout(service));view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(280,View.MeasureSpec.AT_MOST));view.layout(0,0,width,view.getMeasuredHeight());assertTrue(view.getHeight()>0);int rightId=context.getResources().getIdentifier("right_icon","id","android");View right=view.findViewById(rightId);assertTrue(right==null||right.getVisibility()!=View.VISIBLE);Bitmap image=Bitmap.createBitmap(width,view.getHeight(),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(Color.WHITE);view.draw(canvas);write(image,"notification142-system-template-"+width);image.recycle();
            }
        }finally{controller.destroy();}
    }
    @Test public void supportedOemReceivesCachedBluePixelsWithoutRightArtwork()throws Exception{
        Icon first=NotificationBrand.blueIcon(context);assertSame(first,NotificationBrand.blueIcon(context));
        Notification n=NotificationBrand.build(context,new Notification.Builder(context,"tunnel").setSmallIcon(R.drawable.ic_stat_gameboost).setContentTitle("印度尼西亚").setContentText("689 B/s ↑    0 B/s ↓").setOngoing(true).setOnlyAlertOnce(true),notification->{notification.extras.putBoolean("test.oem.custom",true);return true;});
        assertEquals(Icon.TYPE_BITMAP,n.getSmallIcon().getType());assertTrue(n.extras.getBoolean("test.oem.custom"));assertNull(n.getLargeIcon());assertEquals("印度尼西亚",n.extras.getCharSequence(Notification.EXTRA_TITLE));
        android.os.Parcel parcel=android.os.Parcel.obtain();try{n.writeToParcel(parcel,0);parcel.setDataPosition(0);Notification copy=Notification.CREATOR.createFromParcel(parcel);assertNull(copy.getLargeIcon());Bitmap image=icon(copy.getSmallIcon().loadDrawable(context),96);int blue=0,green=0;for(int y=0;y<96;y++)for(int x=0;x<96;x++){int c=image.getPixel(x,y);if(Color.alpha(c)>200&&Color.blue(c)>Color.red(c)+30&&Color.blue(c)>Color.green(c)+10)blue++;if(Color.alpha(c)>200&&Color.green(c)>Color.blue(c)+20&&Color.green(c)>Color.red(c)+20)green++;}assertTrue(blue>400);assertEquals(0,green);assertEquals(Color.WHITE,image.getPixel(48,5));write(image,"notification142-oem-left-icon-pixels");image.recycle();}finally{parcel.recycle();}
    }
    @Test public void missingOrDeniedOemSupportFallsBackToTransparentWhiteStatusIcon(){
        for(NotificationBrand.CustomIconAccess access:new NotificationBrand.CustomIconAccess[]{null,n->false}){
            Notification n=NotificationBrand.build(context,new Notification.Builder(context,"tunnel").setSmallIcon(R.drawable.ic_stat_gameboost).setContentTitle("连接即将到期").setOngoing(true),access);
            assertEquals(R.drawable.ic_stat_gameboost,n.getSmallIcon().getResId());assertNull(n.getLargeIcon());assertEquals("连接即将到期",n.extras.getCharSequence(Notification.EXTRA_TITLE));assertTrue((n.flags&Notification.FLAG_ONGOING_EVENT)!=0);
        }
    }
    public static class OemExtension { public boolean customizedIcon; public final int otherSetting=42; }
    public static class OemNotification extends Notification { public OemExtension extraNotification=new OemExtension(); }
    @Test public void oemCapabilityIsCheckedAndOnlyExistingCustomizationFlagChanges(){
        assertNull(NotificationBrand.miuiAccess(Notification.class,"Xiaomi"));
        assertNull(NotificationBrand.miuiAccess(OemNotification.class,"Google"));
        for(String maker:new String[]{"Xiaomi","REDMI","POCO"}){
            NotificationBrand.CustomIconAccess access=NotificationBrand.miuiAccess(OemNotification.class,maker);assertNotNull(access);
            OemNotification n=new OemNotification();OemExtension original=n.extraNotification;
            assertTrue(access.enable(n));assertSame(original,n.extraNotification);assertTrue(original.customizedIcon);assertEquals(42,original.otherSetting);
            n.extraNotification=null;assertFalse(access.enable(n));
            n.extraNotification=new OemExtension();assertFalse(access.enable(n));assertFalse(n.extraNotification.customizedIcon);
        }
    }
}
