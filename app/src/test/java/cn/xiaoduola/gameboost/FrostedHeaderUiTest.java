package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w393dp-h852dp-mdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FrostedHeaderUiTest {
    private Context context;
    @Before public void reset()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("prototype",0).edit().clear().commit();context.getSharedPreferences("theme_palette",0).edit().clear().commit();ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","header-fixture@example.com")).put("account_profile",new JSONObject().put("profile",new JSONObject().put("nickname","小哆啦").put("avatar","bell")).put("membership",new JSONObject().put("tier",2).put("current_until",System.currentTimeMillis()/1000d+40*86400))));ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",62));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());}
    private void layout(View root,int width,int height){root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);}
    private Bitmap draw(View root,int width,int height,String name)throws Exception{
        layout(root,width,height);new PaletteWidgets().apply(root);root.setAlpha(1);Bitmap pixels=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(pixels));String directory=System.getProperty("gb.qa.output");if(directory!=null&&name!=null)try(FileOutputStream out=new FileOutputStream(new File(directory,"header087-"+name+".png"))){pixels.compress(Bitmap.CompressFormat.PNG,100,out);}return pixels;
    }
    private Rect position(View view){Rect bounds=new Rect(0,0,view.getWidth(),view.getHeight());View root=view.getRootView();if(root instanceof ViewGroup group&&root!=view)group.offsetDescendantRectToMyCoords(view,bounds);return bounds;}
    private TextView title(View root){return root.findViewWithTag("page_title");}
    @Test public void allMainTitlesKeepOneSizeAndPositionDuringScrollAndPull()throws Exception{
        try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
            View decor=c.get().getWindow().getDecorView();Rect first=null;
            for(int tab=0;tab<4;tab++){
                if(tab!=0)decor.findViewWithTag("nav_"+tab).performClick();layout(decor,393,640);TextView title=title(decor);Rect before=position(title);assertEquals(22,title.getTextSize(),.01f);if(first==null)first=before;else{assertEquals(first.left,before.left);assertEquals(first.top,before.top);assertEquals(first.bottom,before.bottom);}
                ElasticScrollView scroll=decor.findViewWithTag("page_scroll");LinearLayout body=(LinearLayout)scroll.getChildAt(0);body.addView(new View(c.get()),new LinearLayout.LayoutParams(-1,1000));layout(decor,393,640);Rect nav=position(decor.findViewWithTag("bottom_nav"));scroll.scrollTo(0,180);Bitmap image=draw(decor,393,640,null);image.recycle();assertEquals(before,position(title));assertEquals(nav,position(decor.findViewWithTag("bottom_nav")));
                scroll.scrollTo(0,0);body.setTranslationY(60);image=draw(decor,393,640,null);image.recycle();assertEquals(before,position(title));assertEquals(22,title.getTextSize(),.01f);body.setTranslationY(0);
            }
        }
    }
    public static class ListPage extends ClientActivity {
        int actions,reads;
        @Override public void onCreate(Bundle state){super.onCreate(state);page("固定标题");pageAction("操作",()->actions++);for(int i=0;i<24;i++){TextView row=label("列表内容 "+i,18,ThemePalette.current().text,false);row.setPadding(14,20,14,20);content.addView(row);}pullToRefresh(()->reads++);}
    }
    @Test public void secondaryTitleBackAndActionsStayPinnedAndRefreshFeedbackIsBelowThem()throws Exception{
        try(var c=Robolectric.buildActivity(ListPage.class).create().start().visible()){
            ListPage page=c.get();View decor=page.getWindow().getDecorView();layout(decor,393,740);TextView heading=title(decor);View back=decor.findViewWithTag("floating_back"),toolbar=decor.findViewWithTag("pinned_toolbar");Rect titleRect=position(heading),backRect=position(back),toolbarRect=position(toolbar);
            ScrollView scroll=(ScrollView)page.content.getParent();PullRefreshLayout refresh=(PullRefreshLayout)scroll.getParent();scroll.scrollTo(0,220);Bitmap image=draw(decor,393,740,"secondary-scrolled");image.recycle();assertEquals(titleRect,position(heading));assertEquals(backRect,position(back));assertEquals(toolbarRect,position(toolbar));assertEquals(18,heading.getTextSize(),.01f);
            int[] at=new int[2];heading.getLocationOnScreen(at);android.view.MotionEvent down=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,at[0]+heading.getWidth()/2f,at[1]+heading.getHeight()/2f,0);UiMotion.touch(page,down);down.recycle();java.util.Map<?,?> pressed=ReflectionHelpers.getStaticField(UiMotion.class,"pressed");assertFalse("a title press must not scale the pinned toolbar or hidden page",pressed.containsKey(decor));
            TextView action=findText(toolbar,"操作");action.performClick();assertEquals(1,page.actions);assertTrue(refresh.performAccessibilityAction(R.id.action_pull_refresh,null));assertEquals(1,page.reads);View indicator=refresh.getChildAt(1);assertTrue(((android.widget.FrameLayout.LayoutParams)indicator.getLayoutParams()).topMargin>=toolbar.getBottom());page.finishPullRefresh();back.performClick();assertTrue(page.isFinishing());
        }
    }
    private TextView findText(View view,String text){if(view instanceof TextView t&&text.contentEquals(t.getText()))return t;if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++){TextView found=findText(g.getChildAt(i),text);if(found!=null)return found;}return null;}
    private static class Pattern extends View {
        private final Paint paint=new Paint();
        Pattern(Context context){super(context);}
        @Override protected void onDraw(Canvas canvas){for(int y=0;y<getHeight();y+=4)for(int x=0;x<getWidth();x+=4){paint.setColor(((x+y)/4)%2==0?0xFFED6565:0xFF387BFF);canvas.drawRect(x,y,x+4,y+4,paint);}}
    }
    @Test public void backdropActuallyBlursContentAndReusesItsSmallBitmapUntilDetached()throws Exception{
        try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
            ScrollView scroll=new ScrollView(c.get());scroll.setFillViewport(true);LinearLayout body=new LinearLayout(c.get());body.setOrientation(LinearLayout.VERTICAL);body.setPadding(18,14,18,24);body.addView(new Pattern(c.get()),new LinearLayout.LayoutParams(-1,1200));scroll.addView(body);LinearLayout header=new LinearLayout(c.get());header.setGravity(Gravity.CENTER_VERTICAL);header.setMinimumHeight(64);TextView text=SoftUi.text(c.get(),"固定标题",22,ThemePalette.current().text,true);header.addView(text);
            FrostedPageLayout page=new FrostedPageLayout(c.get(),scroll,scroll,body,header);c.get().setContentView(page);layout(page,393,640);scroll.scrollTo(0,200);Bitmap image=draw(page,393,640,"blur-pattern");image.recycle();View fog=page.findViewWithTag("header_fog");Bitmap blurred=ReflectionHelpers.getField(fog,"bitmap");assertNotNull(blurred);assertTrue(blurred.getWidth()<120);int low=255,high=0;
            for(int y=7;y<15;y++)for(int x=15;x<blurred.getWidth()-15;x++){int blue=Color.blue(blurred.getPixel(x,y));low=Math.min(low,blue);high=Math.max(high,blue);}
            assertTrue("high frequency backdrop must lose contrast",high-low<55);assertTrue("captured page colors survive before the fog tint",high<240&&low>80);Rect before=position(text);scroll.scrollTo(0,250);image=draw(page,393,640,null);image.recycle();assertSame(blurred,ReflectionHelpers.getField(fog,"bitmap"));assertEquals(before,position(text));c.get().setContentView(new FrameLayout(c.get()));assertTrue(blurred.isRecycled());assertNull(ReflectionHelpers.getField(fog,"bitmap"));
        }
    }
    @Test public void repeatedLayoutsPreservePinnedGeometryAndRefreshFeedback(){
        try(var c=Robolectric.buildActivity(ListPage.class).create().start()){
            View decor=c.get().getWindow().getDecorView();layout(decor,393,640);Rect before=position(title(decor));((ScrollView)c.get().content.getParent()).scrollTo(0,140);layout(decor,393,640);assertEquals(before,position(title(decor)));assertNotNull(decor.findViewWithTag("header_fog"));
        }
    }
    @Test public void narrowLargeTextAndResizedViewportKeepHeadersAndButtonsVisible()throws Exception{
        RuntimeEnvironment.setQualifiers("w320dp-h740dp-mdpi");android.content.res.Configuration config=context.getResources().getConfiguration();config.fontScale=2;context.getResources().updateConfiguration(config,null);
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);Intent intent=new Intent(context,AccountActivity.class).putExtra("page","settings");try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start()){
            View decor=c.get().getWindow().getDecorView();Bitmap image=draw(decor,320,740,mode+"-settings-font2");image.recycle();View toolbar=decor.findViewWithTag("pinned_toolbar"),back=decor.findViewWithTag("floating_back");Rect titleRect=position(title(decor));assertTrue("title vs back: "+titleRect+" / "+position(back),titleRect.left>=position(back).right);assertTrue("title width: "+titleRect,titleRect.right<=320);assertTrue("title inside toolbar: "+titleRect+" / "+position(toolbar),titleRect.bottom<=position(toolbar).bottom);ScrollView scroll=(ScrollView)c.get().content.getParent();scroll.scrollTo(0,180);image=draw(decor,320,480,mode+"-keyboard-height");image.recycle();assertEquals(titleRect,position(title(decor)));Rect cursor=new Rect(0,scroll.getScrollY()+20,100,scroll.getScrollY()+50);int delta=ReflectionHelpers.callInstanceMethod(scroll,"computeScrollDeltaToGetChildRectOnScreen",ReflectionHelpers.ClassParameter.from(Rect.class,cursor));assertTrue("focused content must be scrolled clear of the pinned toolbar",cursor.top-scroll.getScrollY()-delta>=toolbar.getBottom());
        }}
    }
    @Test public void nativeTopAndScrolledPagesRenderInBothModes()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                View decor=c.get().getWindow().getDecorView();Bitmap image=draw(decor,393,640,mode+"-home");image.recycle();decor.findViewWithTag("nav_3").performClick();image=draw(decor,393,640,mode+"-main-top");image.recycle();ScrollView scroll=decor.findViewWithTag("page_scroll");Rect before=position(title(decor));for(int frame=0;frame<24;frame++){scroll.scrollTo(0,Math.round(frame/23f*180));image=draw(decor,393,640,String.format(java.util.Locale.ROOT,"frames-%s-%03d",mode,frame));image.recycle();assertEquals(before,position(title(decor)));}image=draw(decor,393,640,mode+"-main-scrolled");image.recycle();
            }
            Intent intent=new Intent(context,AccountActivity.class).putExtra("page","settings");try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start()){
                View decor=c.get().getWindow().getDecorView();Bitmap image=draw(decor,393,740,mode+"-settings-top");image.recycle();ScrollView scroll=(ScrollView)c.get().content.getParent();scroll.scrollTo(0,180);image=draw(decor,393,740,mode+"-settings-scrolled");image.recycle();
            }
            try(var c=Robolectric.buildActivity(RoutesActivity.class).create().start()){
                JSONArray routes=new JSONArray();for(int i=0;i<12;i++)routes.put(new JSONObject().put("id","fixture-"+i).put("name",i%2==0?"🇮🇩 印度尼西亚 "+(i+1):"🇭🇰 香港 "+(i+1)).put("tier",0).put("usable",true));c.get().renderNodes(routes);View decor=c.get().getWindow().getDecorView();Bitmap image=draw(decor,393,740,mode+"-routes-top");image.recycle();ScrollView scroll=(ScrollView)c.get().content.getParent();scroll.scrollTo(0,200);image=draw(decor,393,740,mode+"-routes-scrolled");image.recycle();
            }
        }
    }
    @Test public void idleAndDownwardPullLeaveTheFirstAccountCardUntouched()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(MainActivity.class).create().start()){
                MainActivity activity=c.get();View decor=activity.getWindow().getDecorView();layout(decor,393,740);decor.findViewWithTag("nav_3").performClick();LinearLayout root=ReflectionHelpers.getField(activity,"root");root.setPadding(0,48,0,24);layout(decor,393,740);View fog=decor.findViewWithTag("header_fog");ScrollView scroll=decor.findViewWithTag("page_scroll");Rect titleRect=position(title(decor));
                for(int pull:new int[]{0,45}){
                    scroll.getChildAt(0).setTranslationY(pull);Bitmap enabled=draw(decor,393,740,mode+(pull==0?"-safe-main-top":"-safe-main-pull"));fog.setVisibility(View.INVISIBLE);Bitmap disabled=draw(decor,393,740,null);assertTrue("no haze or whitening may touch the idle card",enabled.sameAs(disabled));assertNull("idle headers need no backdrop capture",ReflectionHelpers.getField(fog,"bitmap"));enabled.recycle();disabled.recycle();fog.setVisibility(View.VISIBLE);assertEquals(titleRect,position(title(decor)));
                }
                scroll.getChildAt(0).setTranslationY(0);
                for(int offset:new int[]{12,28,48,90,140}){scroll.scrollTo(0,offset);Bitmap image=draw(decor,393,740,mode+"-safe-main-scroll"+offset);image.recycle();assertEquals(titleRect,position(title(decor)));}
            }
            Intent intent=new Intent(context,AccountActivity.class).putExtra("page","settings");try(var c=Robolectric.buildActivity(AccountActivity.class,intent).create().start()){
                View decor=c.get().getWindow().getDecorView();c.get().root.setPadding(0,48,0,24);Bitmap image=draw(decor,393,852,mode+"-safe-settings-top");image.recycle();ScrollView scroll=(ScrollView)c.get().content.getParent();scroll.scrollTo(0,130);image=draw(decor,393,852,mode+"-safe-settings-scrolled");image.recycle();
            }
        }
    }
    private int distance(int a,int b){return Math.max(Math.abs(Color.red(a)-Color.red(b)),Math.max(Math.abs(Color.green(a)-Color.green(b)),Math.abs(Color.blue(a)-Color.blue(b))));}
    @Test public void materialJoinsTheStatusCanvasAndFadesWithoutAColorBand()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);
            try(var c=Robolectric.buildActivity(Activity.class).setup().visible()){
                int fillColor=0xFF7DA7CF;ScrollView scroll=new ScrollView(c.get());LinearLayout body=new LinearLayout(c.get());body.setOrientation(LinearLayout.VERTICAL);body.setPadding(18,14,18,24);View fill=new View(c.get());fill.setBackgroundColor(fillColor);body.addView(fill,new LinearLayout.LayoutParams(-1,1200));scroll.addView(body);
                LinearLayout header=new LinearLayout(c.get());header.setGravity(Gravity.CENTER_VERTICAL);header.setMinimumHeight(64);header.addView(SoftUi.text(c.get(),"固定标题",22,ThemePalette.current().text,true));FrostedPageLayout page=new FrostedPageLayout(c.get(),scroll,scroll,body,header);LinearLayout root=new LinearLayout(c.get());root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(ThemePalette.current().bg);root.setPadding(0,48,0,0);root.addView(page,new LinearLayout.LayoutParams(-1,0,1));c.get().setContentView(root);layout(root,393,740);scroll.scrollTo(0,200);
                Bitmap pixels=draw(root,393,740,mode+"-canvas-transition");try{
                    int x=300,edge=48,height=page.findViewWithTag("header_fog").getHeight(),canvasColor=ThemePalette.current().bg;
                    assertTrue("status area and toolbar must share the canvas tone",distance(pixels.getPixel(x,edge-1),pixels.getPixel(x,edge))<=3);
                    assertTrue("toolbar top must not turn into an opaque white band",distance(pixels.getPixel(x,edge),canvasColor)<=3);
                    int maxStep=0;for(int y=edge+1;y<edge+height;y++)maxStep=Math.max(maxStep,distance(pixels.getPixel(x,y-1),pixels.getPixel(x,y)));assertTrue("no abrupt horizontal edge in a flat backdrop: "+maxStep,maxStep<=12);
                    assertTrue("fade must meet the unmodified page at its lower edge",distance(pixels.getPixel(x,edge+height-1),fillColor)<=5);
                }finally{pixels.recycle();}
            }
        }
    }
}
