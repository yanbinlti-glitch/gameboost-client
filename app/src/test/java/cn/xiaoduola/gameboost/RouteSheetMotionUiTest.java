package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.net.Network;
import android.os.Looper;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows={RouteSheetMotionUiTest.Account.class,RouteSheetMotionUiTest.Paths.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RouteSheetMotionUiTest {
    private static CountDownLatch requested,reply;
    private static JSONArray response;
    @Implements(value=AccountClient.class,isInAndroidSdk=false) public static class Account {
        @Implementation public static String email(Context c){return "route-ui@example.com";}
        @Implementation public static boolean logged(Context c){return true;}
        @Implementation public static String selected(Context c){return "selected";}
        @Implementation public static JSONObject call(Context c,String path,JSONObject body)throws Exception{requested.countDown();if(!reply.await(5,TimeUnit.SECONDS))throw new IOException("fixture timeout");return new JSONObject().put("nodes",new JSONArray(response.toString()));}
    }
    @Implements(value=NetworkPaths.class,isInAndroidSdk=false) public static class Paths {@Implementation public static Network underlying(Context c){return null;}}
    @Before public void setup(){requested=new CountDownLatch(1);reply=new CountDownLatch(1);response=new JSONArray();AppearanceSettings.reset(RuntimeEnvironment.getApplication());ThemePalette.appearance(RuntimeEnvironment.getApplication(),"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);}
    @After public void reset(){reply.countDown();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private JSONArray nodes(int count)throws Exception{JSONArray result=new JSONArray();for(int i=0;i<count;i++)result.put(new JSONObject().put("id",i==0?"selected":"node-"+i).put("name","🇮🇩 印度尼西亚 "+i).put("usable",true));return result;}
    private MotionDialog dialog(RouteSheet sheet){return ReflectionHelpers.getField(sheet,"dialog");}
    private View layout(RouteSheet sheet,int width,int limit){View root=dialog(sheet).getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));root.layout(0,0,width,root.getMeasuredHeight());NativeRender.prepare(root);return root;}
    private void capture(View root,String name)throws Exception{String folder=System.getProperty("gb.qa.output");if(folder==null)return;Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));try(var file=new FileOutputStream(new File(folder,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();}
    @Test public void fullRouteRemainsVisibleAndCannotBeSelectedFromTheDrawer() throws Exception {
        var routes = nodes(3);
        routes.getJSONObject(0).put("load_status","normal");
        routes.getJSONObject(1).put("load_status","medium");
        routes.getJSONObject(2).put("full",true).put("usable",false).put("load_status","full");
        try (var controller=Robolectric.buildActivity(Activity.class).setup().visible();
             RouteSheet sheet=new RouteSheet(controller.get(),()->fail("full route selected"))) {
            sheet.show();
            sheet.render(routes);
            View root=layout(sheet,393,740);
            String[] ids = {"selected","node-1","node-2"};
            String[] states = {"负载正常","负载中等","负载已满"};
            for (int i = 0; i < ids.length; i++) {
                LinearLayout row = root.findViewWithTag("sheet_route:"+ids[i]);
                assertTrue(row.getContentDescription().toString().contains(states[i]));
                assertTrue(row.getChildAt(row.getChildCount()-1) instanceof RouteLoadIcon);
            }
            root.findViewWithTag("sheet_route:node-2").performClick();
            assertEquals(controller.get().getString(R.string.route_full_message),
                    org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
            assertTrue(dialog(sheet).isShowing());
        }
    }

    @Test public void firstFrameAndLoadedEmptyOrLongListsKeepTheSameWindowGeometry()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(RuntimeEnvironment.getApplication(),mode);
            try(var c=Robolectric.buildActivity(Activity.class).setup().visible();RouteSheet sheet=new RouteSheet(c.get(),()->{})){
                ScrollView viewport=ReflectionHelpers.getField(sheet,"scroll");assertEquals(360,viewport.getLayoutParams().height);sheet.show();View root=layout(sheet,393,740);int height=root.getHeight(),top=root.findViewWithTag("route_sheet_viewport").getTop();assertEquals(360,viewport.getHeight());assertEquals(.28f,dialog(sheet).getWindow().getAttributes().dimAmount,0);
                for(int count:new int[]{1,30,0,1}){sheet.render(nodes(count));layout(sheet,393,740);assertEquals(height,root.getHeight());assertEquals(top,viewport.getTop());assertEquals(360,viewport.getHeight());}
                TextView notice=ReflectionHelpers.getField(sheet,"notice");assertSame(viewport,((View)notice.getParent()).getParent());capture(root,"route141-loaded-"+mode);
            }
        }
    }
    @Test public void asyncResultDuringEntranceDoesNotMoveTheHeaderAndCloseStopsLateCallbacks()throws Exception{
        ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);response=nodes(1);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible();RouteSheet sheet=new RouteSheet(c.get(),()->{})){
            sheet.show();View root=layout(sheet,393,740);int height=root.getHeight();Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(requested.await(2,TimeUnit.SECONDS));reply.countDown();ExecutorService reads=ReflectionHelpers.getField(sheet,"reads");reads.submit(()->{}).get(2,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();layout(sheet,393,740);assertEquals(height,root.getHeight());assertNotNull(root.findViewWithTag("sheet_route:selected"));assertEquals(R.style.GameBoost_RouteSheetMotion,dialog(sheet).getWindow().getAttributes().windowAnimations);sheet.close();assertFalse(dialog(sheet).isShowing());sheet.show();assertFalse(dialog(sheet).isShowing());
        }
        requested=new CountDownLatch(1);reply=new CountDownLatch(1);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible();RouteSheet sheet=new RouteSheet(c.get(),()->{})){
            sheet.show();layout(sheet,393,740);Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(requested.await(2,TimeUnit.SECONDS));sheet.close();reply.countDown();ExecutorService reads=ReflectionHelpers.getField(sheet,"reads");assertTrue(reads.awaitTermination(2,TimeUnit.SECONDS));Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));assertFalse(dialog(sheet).isShowing());assertTrue(ReflectionHelpers.<Boolean>getField(sheet,"closed"));assertEquals(0,((LinearLayout)ReflectionHelpers.getField(sheet,"rows")).getChildCount());
        }
    }
    @Test public void narrowLandscapeLargeFontAndKeyboardBoundsFitBeforeDrawing()throws Exception{
        for(int[] size:new int[][]{{393,852,1},{852,393,1},{320,260,2}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Context context=RuntimeEnvironment.getApplication();Configuration config=new Configuration(context.getResources().getConfiguration());config.fontScale=size[2];context.getResources().updateConfiguration(config,null);
            try(var c=Robolectric.buildActivity(Activity.class).setup().visible();RouteSheet sheet=new RouteSheet(c.get(),()->{})){
                sheet.show();LinearLayout panel=ReflectionHelpers.getField(sheet,"body");panel.dispatchApplyWindowInsets(new WindowInsets.Builder().setSystemWindowInsets(Insets.of(0,0,0,24)).build());panel.measure(View.MeasureSpec.makeMeasureSpec(size[0],View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(size[1],View.MeasureSpec.AT_MOST));panel.layout(0,0,size[0],panel.getMeasuredHeight());ScrollView viewport=ReflectionHelpers.getField(sheet,"scroll");assertTrue(panel.getHeight()<=size[1]);assertTrue(viewport.getHeight()>0);assertTrue(viewport.getBottom()<=panel.getHeight()-panel.getPaddingBottom());int height=panel.getHeight();sheet.render(nodes(20));panel.measure(View.MeasureSpec.makeMeasureSpec(size[0],View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(size[1],View.MeasureSpec.AT_MOST));assertEquals(height,panel.getMeasuredHeight());
            }
        }
    }
    @Test public void routeEntrySlidesFromBelowWithoutScalingAndRespectsReducedMotion(){
        Context context=RuntimeEnvironment.getApplication();Animation entry=AnimationUtils.loadAnimation(context,R.anim.route_sheet_enter);entry.initialize(393,458,393,852);entry.setStartTime(0);assertEquals(280,entry.computeDurationHint());float previousY=Float.MAX_VALUE,previousAlpha=0;
        for(int i=0;i<=20;i++){Transformation frame=new Transformation();entry.getTransformation(280*i/20,frame);float[] m=new float[9];frame.getMatrix().getValues(m);assertEquals(1f,m[Matrix.MSCALE_X],0);assertEquals(1f,m[Matrix.MSCALE_Y],0);assertTrue(m[Matrix.MTRANS_Y]<=previousY);assertTrue(frame.getAlpha()>=previousAlpha);previousY=m[Matrix.MTRANS_Y];previousAlpha=frame.getAlpha();}assertEquals(0f,previousY,.001f);assertEquals(1f,previousAlpha,.001f);
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible();RouteSheet sheet=new RouteSheet(c.get(),()->{})){
            sheet.show();assertEquals(0,dialog(sheet).getWindow().getAttributes().windowAnimations);assertEquals(1f,dialog(sheet).getWindow().getDecorView().getAlpha(),0);assertEquals(0f,dialog(sheet).getWindow().getDecorView().getTranslationY(),0);
        }
    }
}
