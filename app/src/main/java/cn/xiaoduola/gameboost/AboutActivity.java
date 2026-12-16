package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Path;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Product information and external links to Duola Core and the community. */
public final class AboutActivity extends ClientActivity {
    private static final String[] LINK_TITLES={"项目","内核","电报群"};
    private static final String[] LINK_URLS={"https://github.com/yanbinlti-glitch/gameboost-client","https://github.com/yanbinlti-glitch/duola-core","https://t.me/+5KXb21oFz_QwM2I1"};
    private AppUpdateController updates;
    private LinearLayout updateButton;
    private MotionDialog externalDialog;
    private android.widget.ProgressBar checkProgress;
    private UpdateCheckIcon checkIcon;
    private android.animation.ObjectAnimator checkRotation;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);updates=new AppUpdateController(this);page("关于应用");installCheckProgress();
        buildBrand();section("更多");
        LinearLayout links=card();links.setPadding(0,0,0,0);links.setTag("about_links");GlassStyle.softShadow(links,4);
        for(int i=0;i<LINK_TITLES.length;i++){
            final int index=i;
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(64));row.setPadding(dp(14),dp(10),dp(14),dp(10));row.setTag("about_link_"+i);
            FrameLayout badge=new FrameLayout(this);badge.setBackground(GlassStyle.inset(this,10));badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);badge.addView(new ReferenceLinkIcon(i),new FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER));row.addView(badge,new LinearLayout.LayoutParams(dp(36),dp(36)));
            LinearLayout words=column();words.setPadding(dp(12),0,dp(8),0);words.addView(label(LINK_TITLES[i],15,ThemePalette.current().text,true));
            String destination=LINK_URLS[i],detailText=destination.isBlank()?"链接待添加":destination.startsWith("https://")?destination.substring(8):destination;
            TextView detail=label(detailText,12,ThemePalette.current().muted,false);detail.setPadding(0,dp(4),0,0);detail.setMaxLines(2);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(detail);
            row.addView(words,new LinearLayout.LayoutParams(0,-2,1));row.addView(new ExternalLinkIcon(),new LinearLayout.LayoutParams(dp(20),dp(20)));
            row.setContentDescription(LINK_TITLES[i]+"，"+(destination.isBlank()?"链接待添加":destination));row.setFocusable(true);row.setOnClickListener(v->showExternalLink(LINK_URLS[index]));UiMotion.bindPress(row);
            links.addView(row);if(i<LINK_TITLES.length-1)divider(links);
        }
        content.addView(links);gap(content,22);section("贡献者");buildContributor();gap(content,18);
        TextView independent=label("本应用为独立项目，与 Supercell 无官方关联。",12,ThemePalette.current().muted,false);independent.setGravity(Gravity.CENTER);content.addView(independent);gap(content,8);
        if(state!=null&&state.getBoolean("about_update_visible"))updates.startup();
    }
    private void buildBrand(){
        LinearLayout hero=column();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setPadding(0,dp(4),0,0);hero.setTag("about_brand");
        ClippedImage icon=new ClippedImage(.25f);icon.setImageDrawable(GlassStyle.brandIcon(this));icon.setBackground(GlassStyle.surface(this,23,GlassStyle.NORMAL));icon.setTag("about_logo");icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);GlassStyle.softShadow(icon,5);
        hero.addView(icon,new LinearLayout.LayoutParams(dp(92),dp(92)));gap(hero,14);
        TextView name=label("小哆啦 · 游戏加速",24,ThemePalette.current().text,true);name.setGravity(Gravity.CENTER);hero.addView(name,new LinearLayout.LayoutParams(-1,-2));gap(hero,10);
        LinearLayout badges=new LinearLayout(this);badges.setGravity(Gravity.CENTER);
        TextView version=chip("v"+BuildConfig.VERSION_NAME,true);version.setTag("about_version");badges.addView(version);
        LinearLayout.LayoutParams badgeGap=new LinearLayout.LayoutParams(-2,-2);badgeGap.setMarginStart(dp(8));badges.addView(chip("独立项目",false),badgeGap);hero.addView(badges);gap(hero,14);
        TextView summary=label("专注 Supercell 国际服的游戏加速工具，\n支持低价区加速并提高对局稳定性。",14,ThemePalette.current().muted,false);summary.setGravity(Gravity.CENTER);hero.addView(summary,new LinearLayout.LayoutParams(-1,-2));gap(hero,18);
        updateButton=new LinearLayout(this);updateButton.setGravity(Gravity.CENTER);updateButton.setMinimumHeight(dp(44));updateButton.setPadding(dp(18),dp(10),dp(18),dp(10));updateButton.setBackground(new PaletteGradientDrawable(this,100,PaletteGradientDrawable.CARD));GlassStyle.softShadow(updateButton,2);updateButton.setTag("about_check_update");
        checkIcon=new UpdateCheckIcon();checkIcon.setTag("about_check_spinner");updateButton.addView(checkIcon,new LinearLayout.LayoutParams(dp(20),dp(20)));
        TextView updateCheck=label("检查更新",15,ThemePalette.current().text,true);updateCheck.setTag("about_check_label");updateCheck.setSingleLine(true);updateCheck.setGravity(Gravity.CENTER_VERTICAL);updateCheck.setPadding(dp(8),0,0,0);updateButton.addView(updateCheck);
        updateButton.setContentDescription("检查更新");updateButton.setFocusable(true);updateButton.setOnClickListener(v->checkUpdate());UiMotion.bindPress(updateButton);hero.addView(updateButton,new LinearLayout.LayoutParams(-2,-2));gap(hero,26);content.addView(hero);
    }
    private TextView chip(String value,boolean selected){
        TextView chip=label(value,12,selected?(ThemePalette.current().defaultColors()?0xFFFFFFFF:ThemePalette.current().onAccent):ThemePalette.current().text,true);chip.setGravity(Gravity.CENTER);chip.setPadding(dp(13),dp(5),dp(13),dp(5));
        chip.setBackground(selected?GlassStyle.gradient(this,16,ThemePalette.current().primaryColors(),0,0):GlassStyle.inset(this,16));return chip;
    }
    private void section(String title){content.addView(label(title,17,ThemePalette.current().text,true));gap(content,12);}
    private void divider(LinearLayout group){View line=new View(this);line.setBackgroundColor(ThemePalette.alpha(ThemePalette.current().line,.65f));LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(.5f));params.setMarginStart(dp(62));params.setMarginEnd(dp(14));group.addView(line,params);}
    private void buildContributor(){
        LinearLayout contributor=card();contributor.setOrientation(LinearLayout.HORIZONTAL);contributor.setGravity(Gravity.CENTER_VERTICAL);contributor.setPadding(dp(14),dp(12),dp(14),dp(12));contributor.setMinimumHeight(dp(84));contributor.setTag("about_contributor");GlassStyle.softShadow(contributor,4);
        ClippedImage avatar=new ClippedImage(.5f);avatar.setImageResource(R.drawable.about_contributor);avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);avatar.setTag("about_contributor_avatar");avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);int size=dp(getResources().getConfiguration().fontScale>1.3f?56:44);contributor.addView(avatar,new LinearLayout.LayoutParams(size,size));
        LinearLayout words=column();words.setPadding(dp(14),0,0,0);words.addView(label("哆啦？",16,ThemePalette.current().text,true));
        TextView role=label("开发与维护",13,ThemePalette.current().muted,false);role.setPadding(0,dp(4),0,0);words.addView(role);
        TextView username=label("@yanbinlti-glitch",12,ThemePalette.current().muted,false);username.setPadding(0,dp(3),0,0);username.setMaxLines(1);username.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(username);
        contributor.addView(words,new LinearLayout.LayoutParams(0,-2,1));contributor.setContentDescription("贡献者：哆啦？，GitHub 用户 yanbinlti-glitch，开发与维护");content.addView(contributor);
    }
    private void showExternalLink(String address){
        if(address==null||address.isBlank()){Toast.makeText(this,"链接暂未添加",Toast.LENGTH_SHORT).show();return;}
        Uri target=Uri.parse(address);if(!"https".equalsIgnoreCase(target.getScheme())||target.getHost()==null||target.getHost().isEmpty()){Toast.makeText(this,"暂不支持此链接",Toast.LENGTH_SHORT).show();return;}
        if(externalDialog!=null)externalDialog.dismissImmediately();
        MotionDialog dialog=new MotionDialog(this);externalDialog=dialog;LinearLayout panel=column();panel.setPadding(dp(22),dp(22),dp(22),dp(20));panel.setBackground(GlassStyle.surface(this,28,GlassStyle.NORMAL));panel.setTag("about_external_dialog");
        panel.addView(label("外部链接",20,ThemePalette.current().text,true));gap(panel,14);TextView url=label(address,16,ThemePalette.current().muted,false);url.setMaxLines(4);url.setEllipsize(android.text.TextUtils.TruncateAt.END);panel.addView(url);gap(panel,24);
        LinearLayout actions=new LinearLayout(this);TextView cancel=dialogAction("取消",false),go=dialogAction("前往",true);cancel.setOnClickListener(v->dialog.dismiss());go.setTag("about_external_confirm");go.setOnClickListener(v->{dialog.dismiss();try{startActivity(new Intent(Intent.ACTION_VIEW,target));}catch(android.content.ActivityNotFoundException unavailable){Toast.makeText(this,"未找到可用的浏览器",Toast.LENGTH_SHORT).show();}});
        actions.addView(cancel,new LinearLayout.LayoutParams(0,dp(48),1));LinearLayout.LayoutParams goParams=new LinearLayout.LayoutParams(0,dp(48),1);goParams.setMarginStart(dp(10));actions.addView(go,goParams);panel.addView(actions);dialog.setContentView(panel);dialog.setOnDismissListener(d->{if(externalDialog==dialog)externalDialog=null;});
        if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);android.view.WindowManager.LayoutParams params=dialog.getWindow().getAttributes();params.dimAmount=.28f;dialog.getWindow().setAttributes(params);dialog.getWindow().setLayout(Math.min(dp(360),getResources().getDisplayMetrics().widthPixels-dp(40)),-2);}
        dialog.show();
    }
    private TextView dialogAction(String title,boolean primary){TextView action=label(title,16,primary?ThemePalette.current().onAccent:ThemePalette.current().text,true);action.setGravity(Gravity.CENTER);action.setBackground(primary?GlassStyle.gradient(this,24,(ThemePalette.current().defaultColors()?new int[]{0xFF2B7BFF,0xFF2B7BFF}:new int[]{ThemePalette.current().accent,ThemePalette.current().accent}),0,0):GlassStyle.inset(this,24));UiMotion.bindPress(action);return action;}
    private void installCheckProgress(){
        checkProgress=new android.widget.ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);checkProgress.setTag("about_check_progress");checkProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);checkProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(ThemePalette.current().accent));checkProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ThemePalette.current().accent));checkProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(2));params.bottomMargin=-dp(2);((LinearLayout)root.findViewWithTag("pinned_toolbar")).addView(checkProgress,params);
    }
    private void stopCheckRotation(){if(checkRotation!=null){checkRotation.cancel();checkRotation=null;}if(checkIcon!=null)checkIcon.setRotation(0);}
    private void checking(boolean value){
        stopCheckRotation();
        if(checkProgress!=null){checkProgress.setIndeterminate(value&&UiMotion.enabled());checkProgress.setMax(100);checkProgress.setProgress(100);checkProgress.setVisibility(value?View.VISIBLE:View.GONE);}
        if(updateButton!=null)updateButton.setContentDescription(value?"正在检查更新":"检查更新");
        if(value&&UiMotion.enabled()&&checkIcon!=null){checkRotation=android.animation.ObjectAnimator.ofFloat(checkIcon,View.ROTATION,0,360);checkRotation.setDuration(900);checkRotation.setInterpolator(new android.view.animation.LinearInterpolator());checkRotation.setRepeatCount(android.animation.ValueAnimator.INFINITE);checkRotation.start();}
    }
    private void checkUpdate(){if(busy){Toast.makeText(this,"正在检查更新…",Toast.LENGTH_SHORT).show();return;}updateButton.setEnabled(false);checking(true);async(()->MessageHub.fetch(this),result->{checking(false);updateButton.setEnabled(true);updates.manual(MessageHub.snapshot(this).optJSONObject("release"));});}
    @Override void error(Exception failure){checking(false);if(updateButton!=null)updateButton.setEnabled(true);Toast.makeText(this,"检查失败，请稍后重试",Toast.LENGTH_SHORT).show();}
    @Override protected void onResume(){super.onResume();if(updates!=null)updates.resume();if(busy)checking(true);}
    @Override protected void onPause(){stopCheckRotation();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){state.putBoolean("about_update_visible",updates!=null&&updates.showing());super.onSaveInstanceState(state);}
    @Override public void onBackPressed(){if(updates!=null&&updates.forced())return;super.onBackPressed();}
    @Override protected void onDestroy(){stopCheckRotation();if(externalDialog!=null)externalDialog.dismissImmediately();if(updates!=null)updates.close();super.onDestroy();}
    private final class UpdateCheckIcon extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Path arrows=new Path();
        private final android.graphics.RectF bounds=new android.graphics.RectF(3.5f,3.5f,20.5f,20.5f);
        UpdateCheckIcon(){super(AboutActivity.this);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);int saved=canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);
            paint.setColor(ThemePalette.current().text);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(2.2f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            canvas.drawArc(bounds,205,155,false,paint);canvas.drawArc(bounds,25,155,false,paint);
            arrows.reset();arrows.moveTo(4.3f,3.4f);arrows.lineTo(4.3f,8.4f);arrows.lineTo(9.3f,8.4f);arrows.moveTo(14.7f,15.6f);arrows.lineTo(19.7f,15.6f);arrows.lineTo(19.7f,20.6f);canvas.drawPath(arrows,paint);canvas.restoreToCount(saved);
        }
    }
    private final class ClippedImage extends ImageView {
        private final Path clip=new Path();private final float fraction;
        ClippedImage(float fraction){super(AboutActivity.this);this.fraction=fraction;}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);float radius=Math.min(w,h)*fraction;clip.reset();clip.addRoundRect(0,0,w,h,radius,radius,Path.Direction.CW);}
        @Override protected void onDraw(Canvas canvas){int saved=canvas.save();canvas.clipPath(clip);super.onDraw(canvas);canvas.restoreToCount(saved);}
    }
    private final class ExternalLinkIcon extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
        ExternalLinkIcon(){super(AboutActivity.this);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);int saved=canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);paint.setColor(ThemePalette.current().muted);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);path.reset();path.moveTo(13,4);path.lineTo(20,4);path.lineTo(20,11);path.moveTo(20,4);path.lineTo(10,14);path.moveTo(8,4);path.lineTo(4,4);path.lineTo(4,20);path.lineTo(20,20);path.lineTo(20,16);canvas.drawPath(path,paint);canvas.restoreToCount(saved);}
    }
    private final class ReferenceLinkIcon extends View {
        private final int kind;
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Path path=new Path();
        ReferenceLinkIcon(int kind){super(AboutActivity.this);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);int saved=canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);paint.setColor(ThemePalette.mix(ThemePalette.current().text,ThemePalette.current().muted,.3f));paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);path.reset();
            if(kind==0){
                path.moveTo(8,7);path.lineTo(3,12);path.lineTo(8,17);path.moveTo(16,7);path.lineTo(21,12);path.lineTo(16,17);path.moveTo(14,4);path.lineTo(10,20);canvas.drawPath(path,paint);
            }else if(kind==1){
                canvas.drawRoundRect(6,6,18,18,3,3,paint);canvas.drawRoundRect(9,9,15,15,1,1,paint);
                for(int pin=9;pin<=15;pin+=3){canvas.drawLine(pin,3,pin,6,paint);canvas.drawLine(pin,18,pin,21,paint);canvas.drawLine(3,pin,6,pin,paint);canvas.drawLine(18,pin,21,pin,paint);}
            }else{
                path.moveTo(3,10);path.lineTo(21,3);path.lineTo(15,21);path.lineTo(10,14);path.close();path.moveTo(10,14);path.lineTo(21,3);canvas.drawPath(path,paint);
            }
            canvas.restoreToCount(saved);
        }
    }
}
