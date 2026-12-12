package cn.xiaoduola.gameboost;
import android.app.Dialog;
import android.content.Context;

/** One compositor window transition; content does not run a second fade or move. */
class MotionDialog extends Dialog {
    MotionDialog(Context context){super(context);if(getWindow()!=null){getWindow().setBackgroundDrawableResource(android.R.color.transparent);getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);getWindow().setDimAmount(.28f);}}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){if(getWindow()!=null)UiMotion.touch(getWindow().getDecorView(),event);return super.dispatchTouchEvent(event);}
    boolean windowMotion(){return true;}
    int windowAnimationStyle(){return R.style.GameBoost_DialogMotion;}
    @Override public void show(){if(getWindow()!=null)getWindow().setWindowAnimations(windowMotion()&&UiMotion.enabled()?windowAnimationStyle():0);super.show();}
    void dismissImmediately(){if(getWindow()!=null){getWindow().setWindowAnimations(0);getWindow().getDecorView().animate().cancel();UiMotion.clear(getWindow().getDecorView());}super.dismiss();}
    @Override public void dismiss(){if(getWindow()!=null&&!UiMotion.enabled())getWindow().setWindowAnimations(0);super.dismiss();}
}
