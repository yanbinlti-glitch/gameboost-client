package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;

/** Grid and continuous HSV spectrum share the same draft color as the three sliders. */
@android.annotation.SuppressLint("ViewConstructor") // Created only by the native editor with a draft and listener.
final class ColorPickerView extends View {
    interface Changed {void color(int value);}
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean grid;
    private final Changed changed;
    private int color;
    private final Path clip=new Path();
    private final float[] hsv=new float[3];
    private Shader spectrum,white,black;
    private static final int[] GRID=grid();
    private static int[] grid(){int[] colors=new int[120];for(int row=0;row<10;row++)for(int column=0;column<12;column++){if(row==0)colors[column]=Color.HSVToColor(new float[]{0,0,1-column/11f});else colors[row*12+column]=Color.HSVToColor(new float[]{(210+column*30)%360,.85f*(1-Math.max(0,row-5)/5f),Math.min(1,.25f+row*.12f)});}return colors;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){clip.reset();clip.addRoundRect(0,0,w,h,SoftUi.dp(getContext(),10),SoftUi.dp(getContext(),10),Path.Direction.CW);spectrum=new LinearGradient(0,0,Math.max(1,w),0,new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED},null,Shader.TileMode.CLAMP);white=new LinearGradient(0,0,0,Math.max(1,h/2f),new int[]{0xFFFFFFFF,0x00FFFFFF},null,Shader.TileMode.CLAMP);black=new LinearGradient(0,h/2f,0,Math.max(1,h),new int[]{0,0xFF000000},null,Shader.TileMode.CLAMP);}
    ColorPickerView(Context c,boolean grid,int color,Changed changed){super(c);this.grid=grid;this.color=color;this.changed=changed;setContentDescription(grid?"颜色网格，轻点选色":"颜色光谱，滑动选色");setFocusable(true);}
    void color(int value){color=value;invalidate();}
    static int gridColor(int column,int row){return GRID[row*12+column];}
    private int at(float x,float y){float fx=Math.max(0,Math.min(.9999f,x/getWidth())),fy=Math.max(0,Math.min(.9999f,y/getHeight()));if(grid)return gridColor((int)(fx*12),(int)(fy*10));float h=fx*360,s=fy<.5f?fy*2:1,v=fy<.5f?1:(1-fy)*2;return Color.HSVToColor(new float[]{h,s,v});}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);int saved=canvas.save();canvas.clipPath(clip);
        if(grid){for(int r=0;r<10;r++)for(int c=0;c<12;c++){paint.setColor(gridColor(c,r));canvas.drawRect(c*getWidth()/12f,r*getHeight()/10f,(c+1)*getWidth()/12f,(r+1)*getHeight()/10f,paint);}}
        else{paint.setShader(spectrum);canvas.drawRect(0,0,getWidth(),getHeight(),paint);paint.setShader(white);canvas.drawRect(0,0,getWidth(),getHeight()/2f,paint);paint.setShader(black);canvas.drawRect(0,getHeight()/2f,getWidth(),getHeight(),paint);paint.setShader(null);Color.colorToHSV(color,hsv);float x=hsv[0]/360*getWidth(),y=(hsv[1]<.999f?hsv[1]/2:1-hsv[2]/2)*getHeight();paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(SoftUi.dp(getContext(),2.5f));paint.setColor(Color.WHITE);canvas.drawCircle(x,y,SoftUi.dp(getContext(),11),paint);paint.setStyle(Paint.Style.FILL);}
        canvas.restoreToCount(saved);
    }
    @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN||e.getActionMasked()==MotionEvent.ACTION_MOVE){getParent().requestDisallowInterceptTouchEvent(true);color=at(e.getX(),e.getY());changed.color(color);invalidate();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;}if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){getParent().requestDisallowInterceptTouchEvent(false);return true;}return super.onTouchEvent(e);}
    @Override public boolean performClick(){super.performClick();return true;}
}
