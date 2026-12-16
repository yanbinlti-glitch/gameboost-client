package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared native Clean Soft UI building blocks; no network or connection ownership. */
final class SoftUi {
    static final int BACK_SIZE=48,BACK_DISC=44,BACK_ICON=22,BACK_ROW_HEIGHT=56,BACK_TITLE=18,BACK_TOP=8,BACK_GAP=10;
    static int dp(Context c,float n){return Math.round(c.getResources().getDisplayMetrics().density*n);}
    static TextView text(Context c,String value,int size,int color,boolean bold){TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setIncludeFontPadding(false);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    static FrameLayout backButton(Context c,Runnable action){
        FrameLayout button=new FrameLayout(c);int color=ThemePalette.current().dark?0xFF1C2432:0xFFFFFFFF;
        button.setTag("floating_back");button.setClipChildren(false);button.setClipToPadding(false);
        FrameLayout surface=new FrameLayout(c);surface.setTag("floating_back_surface");surface.setBackground(GlassStyle.gradient(c,BACK_DISC/2f,new int[]{color,color},0,0));GlassStyle.softShadow(surface,ThemePalette.current().dark?2:5);
        surface.addView(new IconView(c,"arrow_back",ThemePalette.current().text),new FrameLayout.LayoutParams(dp(c,BACK_ICON),dp(c,BACK_ICON),Gravity.CENTER));
        button.addView(surface,new FrameLayout.LayoutParams(dp(c,BACK_DISC),dp(c,BACK_DISC),Gravity.START|Gravity.CENTER_VERTICAL));
        button.setContentDescription("返回");button.setFocusable(true);button.setOnClickListener(v->action.run());UiMotion.bindPress(button);return button;
    }
    static View badge(Context c,String symbol){
        if("supercell_id".equals(symbol)||"supercell_store".equals(symbol)||"supercell_support".equals(symbol)||"ippure_leaf".equals(symbol)){IconView icon=new IconView(c,symbol,0xFFFFFFFF);icon.setTag("functional_icon_badge_"+symbol);icon.setLayoutParams(new LinearLayout.LayoutParams(dp(c,36),dp(c,36)));return icon;}
        int i=switch(symbol){case "key","bolt","pulse","trophy"->0;case "bell","envelope","repair"->1;case "chat","shield","diamond"->2;case "info","devices","person"->3;case "log","refresh","wallet"->4;default->5;};
        int[] pastel={0xFFFEF3C7,0xFFEDE9FE,0xFFDCFCE7,0xFFDBEAFE,0xFFCFFAFE,0xFFF1F5F9};
        int[] ink={0xFFBC8616,0xFF9562D4,0xFF279879,0xFF337EE2,0xFF169DAD,0xFF7F899B};
        ThemePalette palette=ThemePalette.current();if(!palette.defaultColors()&&!palette.options.keepIcons()){java.util.Arrays.fill(ink,palette.accent);for(int n=0;n<pastel.length;n++)pastel[n]=ThemePalette.mix(palette.surface,palette.accent,"ambient".equals(palette.options.style())?.15f:.10f);}
        ThemePalette icons=palette.options.keepIcons()?ThemePalette.matrix("default",palette.dark):palette;FrameLayout box=new FrameLayout(c);box.setTag("functional_icon_badge_"+symbol);int bg=palette.dark?ThemePalette.mix(icons.surface,ink[i],.22f):pastel[i];
        box.setBackground(GlassStyle.gradient(c,10,new int[]{bg,bg},0,0));
        box.addView(new IconView(c,symbol,palette.dark?ThemePalette.mix(ink[i],icons.text,.24f):ink[i]),new FrameLayout.LayoutParams(dp(c,21),dp(c,21),Gravity.CENTER));
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);box.setLayoutParams(new LinearLayout.LayoutParams(dp(c,36),dp(c,36)));return box;
    }
    static LinearLayout row(Context c,String symbol,String title,String detail,Runnable action){
        LinearLayout r=new LinearLayout(c);r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(c,14),dp(c,13),dp(c,14),dp(c,13));r.setMinimumHeight(dp(c,64));r.setBackground(GlassStyle.surface(c,20,GlassStyle.NORMAL));
        r.addView(badge(c,symbol));LinearLayout words=new LinearLayout(c);words.setOrientation(LinearLayout.VERTICAL);words.setPadding(dp(c,12),0,dp(c,8),0);
        words.addView(text(c,title,15,ThemePalette.current().text,true));if(detail!=null&&!detail.isEmpty()){TextView d=text(c,detail,12,ThemePalette.current().muted,false);d.setPadding(0,dp(c,4),0,0);words.addView(d);}
        r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.addView(new IconView(c,"chevron",ThemePalette.current().muted),new LinearLayout.LayoutParams(dp(c,16),dp(c,16)));r.setOnClickListener(v->action.run());r.setFocusable(true);r.setContentDescription(title);return r;
    }
    static View appearance(Activity host){
        LinearLayout panel=new LinearLayout(host);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(host,16),dp(host,16),dp(host,16),dp(host,16));panel.setBackground(GlassStyle.surface(host,20,GlassStyle.NORMAL));
        TextView title=text(host,"外观",18,ThemePalette.current().text,true);panel.addView(title);LinearLayout row=new LinearLayout(host);row.setPadding(0,dp(host,14),0,0);
        String[] modes={ThemePalette.SYSTEM,ThemePalette.LIGHT,ThemePalette.DARK},labels={"跟随系统","浅色模式","暗色模式"},icons={"phone","sun","moon"};
        for(int i=0;i<3;i++){final String mode=modes[i];boolean selected=mode.equals(ThemePalette.appearance(host));LinearLayout cell=new LinearLayout(host);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);cell.setPadding(dp(host,2),dp(host,14),dp(host,2),dp(host,12));cell.setTag("appearance_"+mode);cell.setSelected(selected);cell.setBackground(GlassStyle.gradient(host,16,new int[]{selected?ThemePalette.current().accent:ThemePalette.current().inset,selected?ThemePalette.current().accent:ThemePalette.current().inset},0,0));
            int color=selected?ThemePalette.current().onAccent:ThemePalette.current().text;cell.addView(new IconView(host,icons[i],color),new LinearLayout.LayoutParams(dp(host,27),dp(host,27)));TextView label=text(host,labels[i],12,color,true);label.setPadding(0,dp(host,9),0,0);label.setGravity(Gravity.CENTER);cell.addView(label,new LinearLayout.LayoutParams(-1,-2));cell.setContentDescription(labels[i]+(selected?"，已选":""));cell.setOnClickListener(v->{String before=ThemePalette.appearance(host);long revision=ThemePalette.revision();ThemePalette.appearance(host,mode);if(!before.equals(mode)&&revision==ThemePalette.revision()&&!host.isFinishing())host.recreate();});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);if(i>0)lp.setMarginStart(dp(host,8));row.addView(cell,lp);
        }panel.addView(row,new LinearLayout.LayoutParams(-1,-2));return panel;
    }
    static String membershipRemaining(org.json.JSONObject membership){
        if(membership==null)return "会员状态待同步";double until=membership.optDouble("current_until",0);if(until>0){long days=(long)Math.ceil(Math.max(0,until-System.currentTimeMillis()/1000d)/86400d);return "剩余 "+days+" 天";}return membership.optInt("tier",0)>0?"有效期以账号权益为准":"解锁更多专属线路";
    }
    static void agreement(Context c,android.widget.CheckBox box,String value,Runnable open){
        android.text.SpannableString text=new android.text.SpannableString(value);int from=0;
        while((from=value.indexOf('《',from))>=0){int end=value.indexOf('》',from)+1;if(end<=from)break;text.setSpan(new android.text.style.ClickableSpan(){@Override public void onClick(View view){open.run();}@Override public void updateDrawState(android.text.TextPaint paint){paint.setColor(ThemePalette.current().accent);paint.setUnderlineText(false);}},from,end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);from=end;}
        box.setText(text);box.setTextColor(ThemePalette.current().text);box.setButtonTintList(android.content.res.ColorStateList.valueOf(ThemePalette.current().accent));box.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());box.setHighlightColor(0);box.setPadding(0,dp(c,6),0,dp(c,6));
    }
    private SoftUi(){}
}
