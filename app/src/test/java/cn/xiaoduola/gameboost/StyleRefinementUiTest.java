package cn.xiaoduola.gameboost;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StyleRefinementUiTest {
    private Context context;
    private static final String[] STYLES={"vivid","ambient","soft","mono"};
    @Before public void setup(){context=RuntimeEnvironment.getApplication();AppearanceSettings.reset(context);ThemePalette.appearance(context,"light");ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",0f);ReflectionHelpers.setStaticField(AccountClient.class,"cached",new org.json.JSONObject());ReflectionHelpers.setStaticField(TunnelService.class,"snapshot",new TunnelService.Snapshot(TunnelService.Phase.IDLE,"","coc",7));ReflectionHelpers.setStaticField(ProbeRunner.class,"snapshot",new ProbeRunner.Snapshot(new ProbeStats.Result("—","—","—","未连接"),"未检测"));}
    @After public void restore(){AppearanceSettings.reset(context);ReflectionHelpers.setStaticField(ValueAnimator.class,"sDurationScale",1f);}
    private void layout(View view,int w,int h){view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));view.layout(0,0,w,h);view.setAlpha(1);NativeRender.prepare(view);}
    private void write(Bitmap bitmap,String name)throws Exception{String path=System.getProperty("gb.qa.output");if(path!=null)try(var out=new FileOutputStream(new File(path,name+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}}
    private void capture(View view,int w,int h,String name)throws Exception{layout(view,w,h);Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);NativeRender.draw(view,new Canvas(bitmap));write(bitmap,name);bitmap.recycle();}
    private String text(View view){String s=view instanceof TextView t?t.getText().toString():"";if(view instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)s+="\n"+text(g.getChildAt(i));return s;}
    private void gray(int color){assertEquals(Color.red(color),Color.green(color));assertEquals(Color.green(color),Color.blue(color));}
    private double contrast(int a,int b){double x=ThemePalette.luminance(a),y=ThemePalette.luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    @Test public void removedFeaturesCannotRemainEnabledAfterUpgrade(){
        context.getSharedPreferences(AppearanceSettings.STORE,0).edit().putBoolean("black",true).putInt("glass",2).putInt("seed",0xFF8748EB).putString("style","vivid").putString("font","serif").putInt("percent",125).apply();ThemePalette.appearance(context,"dark");assertTrue(ThemePalette.luminance(ThemePalette.current().bg)<.03);assertFalse(context.getSharedPreferences(AppearanceSettings.STORE,0).contains("black"));assertFalse(context.getSharedPreferences(AppearanceSettings.STORE,0).contains("glass"));assertEquals(0xFF8748EB,ThemePalette.current().options.seed());assertEquals(125,ThemePalette.current().options.percent());assertEquals("serif",ThemePalette.current().options.font());Bundle b=ThemePalette.current().options.bundle();assertFalse(b.containsKey("black"));assertFalse(b.containsKey("glass"));
        Bundle old=new Bundle();old.putBoolean("black",true);old.putInt("glass",2);old.putInt("seed",0xFF0055AA);assertEquals(0xFF0055AA,AppearanceSettings.from(old).seed());
    }
    @Test public void allFourStylesHaveDistinctReadableSchemesWithOrWithoutManualColors(){
        for(boolean dark:new boolean[]{false,true})for(int seed:new int[]{0,0xFF007AFF,0xFFFFCF15,0xFF8748EB,0xFFFFFFFF,0xFF111111}){
            Set<String> schemes=new HashSet<>();
            for(String style:STYLES){AppearanceSettings.Values values=new AppearanceSettings.Values(seed,style,false,false,"default",0);ThemePalette p=ThemePalette.preview(dark,values);schemes.add(p.accent+":"+p.secondary+":"+p.bg+":"+p.inset);assertEquals(seed,p.options.seed());assertTrue(contrast(p.text,p.surface)>7);if(!p.defaultColors()){assertTrue(style+" accent contrast",contrast(p.accent,p.surface)>=4.5);assertTrue(style+" button start contrast",contrast(p.accent,p.onAccent)>=4.5);assertTrue(style+" button end contrast",contrast(p.secondary,p.onAccent)>=4.5);}if(style.equals("mono"))for(int color:new int[]{p.accent,p.secondary,p.bg,p.surface,p.surfaceRaised,p.inset,p.line,p.text,p.muted,p.brand})gray(color);}
            assertEquals("schemes must remain distinct for seed "+seed,4,schemes.size());
        }
    }
    @Test public void defaultSeedStillRecolorsRealHomeButtonsNavAndMetricCards()throws Exception{
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            for(String style:STYLES){AppearanceSettings.put(context,"style",style);ThemePalette p=ThemePalette.current();assertEquals(0,p.options.seed());
                try(var c=Robolectric.buildActivity(MainActivity.class).create().start().visible()){
                    View decor=c.get().getWindow().getDecorView();capture(decor,393,852,"style127-home-"+mode+"-"+style);TextView button=decor.findViewWithTag("game_action");int[] colors=((GradientDrawable)button.getBackground()).getColors();assertArrayEquals(GlassStyle.boostColors(false),colors);assertNotNull(decor.findViewWithTag("bottom_nav"));assertTrue(decor.findViewWithTag("bottom_nav").getHeight()>0);
                    if(style.equals("mono")){for(int color:colors)gray(color);gray(button.getCurrentTextColor());GradientDrawable selected=(GradientDrawable)decor.findViewWithTag("nav_selection").getBackground();for(int color:selected.getColors())gray(color);}
                    if(style.equals("soft"))assertNotEquals(mode.equals("dark")?0xFF3B8BFF:0xFF2B7BFF,p.accent);
                }
            }
        }
    }
    @Test public void darkMonochromeSecondaryButtonsUseDarkReadableInk()throws Exception{
        ThemePalette.appearance(context,"dark");AppearanceSettings.put(context,"style","mono");ThemePalette palette=ThemePalette.current();
        try(var c=Robolectric.buildActivity(AccountActivity.class,new android.content.Intent(context,AccountActivity.class).putExtra("page","login")).create().start().visible()){
            View decor=c.get().getWindow().getDecorView();capture(decor,393,852,"style127-auth-dark-mono");TextView submit=decor.findViewWithTag("auth_submit");assertNotNull(submit);assertEquals(palette.onAccent,submit.getCurrentTextColor());for(int color:((GradientDrawable)submit.getBackground()).getColors())assertTrue(contrast(color,submit.getCurrentTextColor())>=4.5);
            View panel=SoftUi.appearance(c.get());LinearLayout selected=panel.findViewWithTag("appearance_dark");TextView label=(TextView)selected.getChildAt(1);assertEquals(palette.onAccent,label.getCurrentTextColor());assertTrue(contrast(label.getCurrentTextColor(),palette.accent)>=4.5);
        }
    }
    private void focusStyle(ThemeSettingsActivity a){View decor=a.getWindow().getDecorView();layout(decor,393,852);View row=a.content.findViewWithTag("theme_style");Rect rect=new Rect(0,0,row.getWidth(),row.getHeight());a.content.offsetDescendantRectToMyCoords(row,rect);((ScrollView)a.content.getParent()).scrollTo(0,Math.max(0,rect.top-250));layout(decor,393,852);}
    private void capturePopup(ThemeSettingsActivity a,PopupWindow popup,String name)throws Exception{
        View content=popup.getContentView();int width=popup.getWidth();content.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(700,View.MeasureSpec.AT_MOST));content.layout(0,0,width,content.getMeasuredHeight());View anchor=a.content.findViewWithTag("theme_style");int[] at=new int[2];anchor.getLocationOnScreen(at);int x=Math.max(0,Math.min(393-width,at[0]+anchor.getWidth()-width+12)),y=at[1]+anchor.getHeight()-3;if(y+content.getHeight()>852)y=at[1]-content.getHeight()+3;assertTrue(y>=0);Bitmap image=Bitmap.createBitmap(393,852,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);NativeRender.draw(a.getWindow().getDecorView(),canvas);canvas.translate(x,y);NativeRender.draw(content,canvas);write(image,name);image.recycle();
    }
    @Test public void popoverAlsoUsesTheSelectedAppTypeface(){
        AppearanceSettings.put(context,"font","serif");try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            ThemeSettingsActivity a=c.get();focusStyle(a);a.content.findViewWithTag("theme_style").performClick();PopupWindow popup=ReflectionHelpers.getField(a,"stylePopup");LinearLayout row=popup.getContentView().findViewWithTag("style_option_vivid");assertEquals(Typeface.create("serif",Typeface.NORMAL),((TextView)row.getChildAt(0)).getTypeface());popup.dismiss();assertFalse(popup.isShowing());
        }
    }
    @Test public void roundPopoverUsesSinglePlainCheckAndActuallyAppliesStyles()throws Exception{
        for(String mode:new String[]{"light","dark"}){ThemePalette.appearance(context,mode);AppearanceSettings.put(context,"style","vivid");try(var c=Robolectric.buildActivity(ThemeSettingsActivity.class).create().start().visible()){
            ThemeSettingsActivity a=c.get();View decor=a.getWindow().getDecorView();capture(decor,393,852,"style127-settings-"+mode+"-top");capture(decor,393,a.content.getMeasuredHeight()+100,"style127-settings-"+mode+"-full");assertFalse(text(decor).contains("纯黑模式"));assertFalse(text(decor).contains("液态玻璃"));
            for(String style:STYLES){focusStyle(a);a.content.findViewWithTag("theme_style").performClick();PopupWindow popup=ReflectionHelpers.getField(a,"stylePopup");assertTrue(popup.isShowing());LinearLayout menu=popup.getContentView().findViewWithTag("style_menu");assertEquals(4,menu.getChildCount());int selected=0;for(int i=0;i<4;i++){View child=menu.getChildAt(i);if(child.isSelected())selected++;assertFalse(child instanceof CompoundButton);}assertEquals(1,selected);assertTrue(((GradientDrawable)menu.getBackground()).getCornerRadius()>=20);if(style.equals("vivid"))capturePopup(a,popup,"style127-menu-"+mode);
                menu.findViewWithTag("style_option_"+style).performClick();assertFalse(popup.isShowing());assertEquals(style,ThemePalette.current().options.style());assertEquals(0,ThemePalette.current().options.seed());assertEquals(style,AppearanceSettings.read(context).style());
            }
            focusStyle(a);a.content.findViewWithTag("theme_style").performClick();PopupWindow open=ReflectionHelpers.getField(a,"stylePopup");c.stop().destroy();assertFalse(open.isShowing());
        }}
    }
}
