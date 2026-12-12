package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi",shadows=AboutPageUiTest.Hub.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UnifiedDialogsUiTest {
    private Context context;
    @Before public void reset(){context=RuntimeEnvironment.getApplication();ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");}
    @After public void cleanup(){ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void settle(){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));}
    private View named(AlertDialog dialog,String name){return dialog.findViewById(dialog.getContext().getResources().getIdentifier(name,"id","android"));}
    private void layout(View view,int width,int height,boolean exact){view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,exact?View.MeasureSpec.EXACTLY:View.MeasureSpec.AT_MOST));view.layout(0,0,width,view.getMeasuredHeight());view.setAlpha(1);view.setTranslationY(0);}
    private void write(Bitmap image,String name)throws Exception{String out=System.getProperty("gb.qa.output");if(out!=null)try(var file=new FileOutputStream(new File(out,name+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,file);}image.recycle();}
    private void capture(Activity host,AlertDialog dialog,String name,int width,int height)throws Exception{
        settle();View page=host.getWindow().getDecorView();layout(page,width,height,true);NativeRender.prepare(page);
        View modal=dialog.getWindow().getDecorView();int modalWidth=dialog.getWindow().getAttributes().width;layout(modal,modalWidth,height-48,false);NativeRender.prepare(modal);
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(page,canvas);canvas.drawColor(0x47000000);canvas.translate((width-modalWidth)/2f,(height-modal.getHeight())/2f);NativeRender.draw(modal,canvas);write(image,name);
    }
    private void check(AlertDialog dialog,int buttons){
        ViewGroup actions=dialog.getWindow().getDecorView().findViewWithTag("palette_dialog_actions");assertNotNull(actions);assertEquals(buttons,actions.getChildCount());
        for(int i=0;i<buttons;i++){TextView button=(TextView)actions.getChildAt(i);assertTrue(button.getWidth()>0);assertTrue(button.getRight()<=actions.getWidth()-actions.getPaddingRight());assertTrue(button.getHeight()>=48);assertFalse(button.getIncludeFontPadding());assertNotNull(button.getBackground());assertTrue(button.getTypeface().isBold());}
        TextView title=(TextView)named(dialog,"alertTitle");assertTrue(title.getTypeface().isBold());assertEquals(.28f,dialog.getWindow().getAttributes().dimAmount,.001f);
    }
    @Test public void resetAndLatestUseFullPillsInBothAppearances()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var controller=Robolectric.buildActivity(ThemeSettingsActivity.class).setup().visible()){
                ThemeSettingsActivity a=controller.get();a.getWindow().getDecorView().findViewWithTag("theme_reset").performClick();AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();capture(a,dialog,"dialog132-reset-"+mode,393,852);check(dialog,2);assertEquals(LinearLayout.HORIZONTAL,((LinearLayout)dialog.getButton(-1).getParent()).getOrientation());
                assertEquals(ThemePalette.current().onAccent,dialog.getButton(-1).getCurrentTextColor());dialog.getButton(-2).performClick();settle();assertFalse(dialog.isShowing());assertFalse(a.isFinishing());
            }
            try(var controller=Robolectric.buildActivity(AboutActivity.class).setup().visible()){
                AboutActivity a=controller.get();AppUpdateController updates=ReflectionHelpers.getField(a,"updates");updates.manual(null);AlertDialog dialog=ReflectionHelpers.getField(updates,"dialog");capture(a,dialog,"dialog132-latest-"+mode,393,852);check(dialog,1);
                assertTrue(dialog.getButton(-1).getWidth()>=300);assertNull(dialog.getWindow().getDecorView().findViewWithTag("popup_artwork_rocket"));dialog.getButton(-1).performClick();settle();assertFalse(updates.showing());
            }
        }
    }
    @Test public void callbacksCancelAndInputValidationSurviveReparenting()throws Exception{
        try(var controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            Activity a=controller.get();EditText input=new EditText(a);input.setSingleLine();AtomicInteger saved=new AtomicInteger(),restored=new AtomicInteger(),cancelled=new AtomicInteger();
            AlertDialog dialog=new PaletteDialogBuilder(a).setTitle("修改设备名称").setView(input).setNeutralButton("恢复默认",(d,w)->restored.incrementAndGet()).setNegativeButton("取消",(d,w)->cancelled.incrementAndGet()).setPositiveButton("保存",null).create();
            dialog.setOnShowListener(d->{PaletteDialogBuilder.style(dialog);dialog.getButton(-1).setOnClickListener(v->{if(input.getText().toString().isBlank()){input.setError("请输入设备名称");return;}saved.incrementAndGet();dialog.dismiss();});});
            dialog.show();capture(a,dialog,"dialog132-input-three-actions",393,852);check(dialog,3);Button save=dialog.getButton(-1);PaletteDialogBuilder.style(dialog);assertSame(save,dialog.getButton(-1));assertEquals(3,((ViewGroup)save.getParent()).getChildCount());save.performClick();settle();assertTrue(dialog.isShowing());assertEquals(0,saved.get());input.setText("我的手机");save.performClick();settle();assertEquals(1,saved.get());assertEquals(0,restored.get());assertEquals(0,cancelled.get());assertFalse(dialog.isShowing());
            AlertDialog cancel=new PaletteDialogBuilder(a).setMessage("取消操作").setNegativeButton("取消",(d,w)->cancelled.incrementAndGet()).show();settle();cancel.getButton(-2).performClick();settle();assertEquals(1,cancelled.get());assertEquals(0,restored.get());
        }
    }
    @Test public void longTextAndLargeFontKeepActionsReachable()throws Exception{
        for(int[] size:new int[][]{{320,640,2},{852,393,1}}){
            RuntimeEnvironment.setQualifiers("w"+size[0]+"dp-h"+size[1]+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=size[2];context.getResources().updateConfiguration(config,null);
            try(var controller=Robolectric.buildActivity(Activity.class).setup().visible()){
                Activity a=controller.get();AlertDialog dialog=new PaletteDialogBuilder(a).setTitle("用户协议和隐私政策").setMessage("账号与加速连接不受影响。\n".repeat(35)).setNegativeButton("取消",null).setPositiveButton("已阅读并同意",null).show();capture(a,dialog,"dialog132-long-"+size[0],size[0],size[1]);check(dialog,2);View modal=dialog.getWindow().getDecorView();int[] position=new int[2];dialog.getButton(-1).getLocationInWindow(position);assertTrue(position[1]+dialog.getButton(-1).getHeight()<=modal.getHeight());assertTrue(modal.getHeight()<=size[1]-48);View scroll=named(dialog,"scrollView");assertTrue(scroll.getHeight()>0);dialog.dismiss();
            }
        }
    }
    @Test public void themedGradientAndDestructiveActionsKeepReadableLabels()throws Exception{
        AppearanceSettings.selectColors(context,0xFF007AFF,0xFFCB30B5,65,true,null);
        try(var controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            AlertDialog dialog=new PaletteDialogBuilder(controller.get()).setTitle("切换线路？").setMessage("将停止当前加速，切换后可重新连接").setNegativeButton("取消",null).setPositiveButton("停止并切换",null).show();capture(controller.get(),dialog,"dialog132-gradient",393,852);check(dialog,2);assertArrayEquals(ThemePalette.current().primaryColors(),((android.graphics.drawable.GradientDrawable)dialog.getButton(-1).getBackground()).getColors());assertEquals(ThemePalette.current().onAccent,dialog.getButton(-1).getCurrentTextColor());PaletteDialogBuilder.destructive(dialog);assertEquals(android.graphics.Color.WHITE,dialog.getButton(-1).getCurrentTextColor());assertArrayEquals(new int[]{ThemePalette.ERROR,ThemePalette.ERROR},((android.graphics.drawable.GradientDrawable)dialog.getButton(-1).getBackground()).getColors());dialog.dismiss();
        }
    }
    @Test public void itemSelectionAndCancellationRetainPlatformSemantics(){
        try(var controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            AtomicInteger selected=new AtomicInteger(-1),cancel=new AtomicInteger();AlertDialog dialog=new PaletteDialogBuilder(controller.get()).setTitle("快捷操作").setItems(new String[]{"发送诊断","返回"},(d,w)->selected.set(w)).setNegativeButton("取消",null).setOnCancelListener(d->cancel.incrementAndGet()).show();settle();ListView list=dialog.getListView();assertNotNull(list);list.performItemClick(list.getAdapter().getView(1,null,list),1,1);settle();assertEquals(1,selected.get());assertFalse(dialog.isShowing());assertEquals(0,cancel.get());
            dialog=new PaletteDialogBuilder(controller.get()).setMessage("等待确认").setPositiveButton("知道了",null).setOnCancelListener(d->cancel.incrementAndGet()).show();settle();dialog.cancel();settle();assertEquals(1,cancel.get());
        }
    }
}
