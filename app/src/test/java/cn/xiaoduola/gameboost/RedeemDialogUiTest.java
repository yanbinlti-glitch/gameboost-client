package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.io.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RedeemDialogUiTest {
    private Context context;
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("theme_palette",0).edit().clear().commit();context.getSharedPreferences("prototype",0).edit().clear().commit();
        ThemePalette.select(context,"default",false);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);
        JSONObject membership=new JSONObject().put("tier",2).put("current_until",System.currentTimeMillis()/1000d+86400*50);
        ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject().put("account",new JSONObject().put("email","preview@example.com")).put("account_profile",new JSONObject().put("membership",membership)));
    }
    @After public void restore(){ReflectionHelpers.setStaticField(AccountClient.class,"cached",new JSONObject());ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void size(int width,int height,float scale){RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");Configuration config=context.getResources().getConfiguration();config.fontScale=scale;context.getResources().updateConfiguration(config,null);}
    private View layout(MotionDialog dialog,int maximum){View root=dialog.getWindow().getDecorView();root.measure(View.MeasureSpec.makeMeasureSpec(dialog.getWindow().getAttributes().width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(maximum,View.MeasureSpec.AT_MOST));root.layout(0,0,root.getMeasuredWidth(),root.getMeasuredHeight());NativeRender.prepare(root);return root;}
    private Rect area(View root,View child){Rect r=new Rect(0,0,child.getWidth(),child.getHeight());((ViewGroup)root).offsetDescendantRectToMyCoords(child,r);return r;}
    private void save(Bitmap bitmap,String name)throws Exception{String dir=System.getProperty("gb.qa.output");if(dir!=null){File target=new File(dir,name+".png");target.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(target)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}bitmap.recycle();}
    private void savePanel(View root,String name)throws Exception{Bitmap image=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);NativeRender.draw(root,new Canvas(image));save(image,name);}
    @Test public void compactSheetHasCenteredTitleHandleAndFullWidthActionInBothThemes()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var host=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                View page=host.get().getWindow().getDecorView();page.findViewWithTag("nav_3").performClick();page.measure(View.MeasureSpec.makeMeasureSpec(393,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(852,View.MeasureSpec.EXACTLY));page.layout(0,0,393,852);NativeRender.prepare(page);
                MotionDialog dialog=RedeemDialog.show(host.get(),()->{});try{
                    View root=layout(dialog,780),viewport=root.findViewWithTag("redeem_viewport"),card=root.findViewWithTag("redeem_card"),submit=root.findViewWithTag("redeem_submit"),cancel=root.findViewWithTag("redeem_cancel");
                    Rect outer=area(root,viewport),panel=area(root,card);assertEquals(12,outer.bottom-panel.bottom);assertEquals(6,panel.left-outer.left);assertEquals(6,outer.right-panel.right);assertTrue(card.getElevation()>0);assertTrue(card.getClipToOutline());assertNull(cancel);assertNull(root.findViewWithTag("redeem_paste"));assertNull(root.findViewWithTag("redeem_description"));assertEquals(area(root,root.findViewWithTag("redeem_input")).left,area(root,submit).left);assertEquals(area(root,root.findViewWithTag("redeem_input")).right,area(root,submit).right);assertEquals(panel.centerX(),area(root,root.findViewWithTag("redeem_handle")).centerX());assertEquals(Gravity.CENTER,((TextView)root.findViewWithTag("redeem_title")).getGravity());assertTrue(area(root,submit).bottom<=panel.bottom-20);assertFalse(root.findViewWithTag("redeem_input").hasFocus());
                    WindowManager.LayoutParams params=dialog.getWindow().getAttributes();assertEquals(Gravity.BOTTOM,params.gravity);assertTrue((params.getFitInsetsTypes()&WindowInsets.Type.ime())!=0);assertTrue((params.getFitInsetsTypes()&WindowInsets.Type.systemBars())!=0);assertEquals(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,params.softInputMode&WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE);
                    savePanel(root,"redeem154-sheet-"+mode+"-panel");Bitmap screen=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(screen);NativeRender.draw(page,canvas);canvas.drawColor(0x47000000);canvas.save();canvas.translate((393-root.getWidth())/2f,852-24-root.getHeight());NativeRender.draw(root,canvas);canvas.restore();save(screen,"redeem154-sheet-"+mode);
                }finally{dialog.dismissImmediately();}
            }
        }
    }
    @Test public void narrowLargeFontAndReducedKeyboardSpaceKeepTheActionReachable()throws Exception{
        for(int[] bounds:new int[][]{{320,640},{852,393}}){size(bounds[0],bounds[1],2f);
            try(var host=Robolectric.buildActivity(Activity.class).setup()){
                MotionDialog dialog=RedeemDialog.show(host.get(),()->{});try{
                    View root=layout(dialog,280);assertTrue(root.getHeight()<=280);ScrollView scroll=root.findViewWithTag("redeem_scroll");View card=root.findViewWithTag("redeem_card"),submit=root.findViewWithTag("redeem_submit"),title=root.findViewWithTag("redeem_title");assertEquals(0,((TextView)title).getLayout().getEllipsisCount(((TextView)title).getLineCount()-1));scroll.scrollTo(0,scroll.getChildAt(0).getHeight());Rect action=area(root,submit),panel=area(root,card);assertTrue(action.top>=panel.top);assertTrue(action.bottom<=panel.bottom);assertTrue(action.left>=panel.left&&action.right<=panel.right);assertEquals(1,((TextView)submit).getLineCount());assertEquals(LinearLayout.VERTICAL,((LinearLayout)root.findViewWithTag("redeem_actions")).getOrientation());assertEquals(12,area(root,root.findViewWithTag("redeem_viewport")).bottom-panel.bottom);savePanel(root,"redeem154-keyboard-large-"+bounds[0]);
                }finally{dialog.dismissImmediately();}
            }
        }
    }
    @Test public void oneWindowTransitionEasesMonotonicallyAndRespectsDisabledAnimations()throws Exception{
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            for(boolean enabled:new boolean[]{true,false}){
                ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",enabled?1f:0f);MotionDialog dialog=RedeemDialog.show(host.get(),()->{});try{
                    View root=layout(dialog,780);assertEquals(enabled?R.style.GameBoost_RedeemCardMotion:0,dialog.getWindow().getAttributes().windowAnimations);assertEquals(.28f,dialog.getWindow().getAttributes().dimAmount,.001f);assertEquals(1,root.getAlpha(),.001f);assertEquals(1,root.getScaleY(),.001f);assertNull(root.getAnimation());
                    if(enabled){Animation motion=AnimationUtils.loadAnimation(host.get(),R.anim.redeem_card_enter);motion.initialize(root.getWidth(),root.getHeight(),root.getWidth(),root.getHeight());motion.setStartTime(0);assertEquals(280,motion.computeDurationHint());float previousAlpha=-1,previousY=Float.MAX_VALUE;for(int t=0;t<=280;t+=20){Transformation frame=new Transformation();motion.getTransformation(t,frame);float[] matrix=new float[9];frame.getMatrix().getValues(matrix);assertTrue(frame.getAlpha()>=previousAlpha);assertTrue(matrix[Matrix.MTRANS_Y]<=previousY+.001f);assertEquals(1,matrix[Matrix.MSCALE_X],.001f);assertEquals(1,matrix[Matrix.MSCALE_Y],.001f);previousAlpha=frame.getAlpha();previousY=matrix[Matrix.MTRANS_Y];if(t==140)assertTrue(frame.getAlpha()>.5f);}assertEquals(1,previousAlpha,.001f);assertEquals(0,previousY,.001f);}
                }finally{dialog.dismissImmediately();assertFalse(dialog.isShowing());}
            }
        }
    }
    @Test public void pasteAndValidationKeepCodesOutOfSavedState()throws Exception{
        try(var host=Robolectric.buildActivity(Activity.class).setup()){
            MotionDialog dialog=RedeemDialog.show(host.get(),()->{});try{
                View root=layout(dialog,780);EditText input=root.findViewWithTag("redeem_input");assertFalse(input.isSaveEnabled());((ClipboardManager)host.get().getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("fixture","abcd-efgh jklm-2345"));input.requestFocus();input.onTextContextMenuItem(android.R.id.paste);assertEquals("ABCDEFGHJKLM2345",input.getText().toString());input.setText("bad");root.findViewWithTag("redeem_submit").performClick();TextView status=root.findViewWithTag("redeem_status");assertEquals(View.VISIBLE,status.getVisibility());assertEquals(host.get().getString(R.string.redeem_invalid_format),status.getText().toString());assertTrue(input.isEnabled());dialog.cancel();assertFalse(dialog.isShowing());
            }finally{dialog.dismissImmediately();}
        }
    }
}
