package cn.xiaoduola.gameboost;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Server-backed monthly SVIP gift, with a read-only fallback for older platforms. */
final class MonthlyTimeDialog {
    private static final int[] HOURS={1,12,24,36,48,50};
    private static final String MESSAGE="membership_monthly_time_message";

    static AlertDialog create(ClientActivity host,LocalGrowth.State state) {
        return create(host,state,null,null);
    }
    static AlertDialog create(ClientActivity host,LocalGrowth.State state,org.json.JSONObject server,Runnable onClaim) {
        AlertDialog dialog=new PaletteDialogBuilder(host).setTitle("每月赠时长").setMessage(description(state))
            .setPositiveButton("领取",null).setNegativeButton("取消",null).create();
        TextView message=dialog.findViewById(android.R.id.message);if(message!=null)message.setTag(MESSAGE);
        Button claim=dialog.getButton(AlertDialog.BUTTON_POSITIVE),cancel=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        claim.setTag("monthly_time_claim");cancel.setTag("monthly_time_cancel");
        claim.setOnClickListener(v->{if(onClaim!=null)onClaim.run();else Toast.makeText(host,"SVIP赠送时长领取暂未开放",Toast.LENGTH_SHORT).show();});
        LinearLayout actions=(LinearLayout)claim.getParent();actions.removeView(claim);actions.removeView(cancel);actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1),right=new LinearLayout.LayoutParams(0,-2,1);right.setMarginStart(host.dp(10));
        actions.addView(claim,left);actions.addView(cancel,right);
        ThemePalette p=ThemePalette.current();GradientDrawable outline=new GradientDrawable();outline.setColor(Color.TRANSPARENT);outline.setCornerRadius(host.dp(24));outline.setStroke(Math.max(1,host.dp(.75f)),ThemePalette.alpha(p.accent,.7f));
        cancel.setBackgroundTintList(null);cancel.setBackground(outline);cancel.setTextColor(p.accent);cancel.setElevation(0);
        for(Button button:new Button[]{claim,cancel}){button.setPadding(host.dp(12),host.dp(10),host.dp(12),host.dp(10));button.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        actions.setMinimumHeight(0);int width=dialog.getWindow().getAttributes().width;
        actions.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));actions.setMinimumHeight(actions.getMeasuredHeight());
        claim.setEnabled(state!=null);update(dialog,state,server,false);return dialog;
    }
    static void update(Dialog dialog,LocalGrowth.State state) {
        update(dialog,state,null,false);
    }
    static void update(Dialog dialog,LocalGrowth.State state,org.json.JSONObject server,boolean busy) {
        if(dialog==null||dialog.getWindow()==null)return;
        TextView message=dialog.getWindow().getDecorView().findViewWithTag(MESSAGE);if(message==null)return;
        message.setText(server==null||state==null?description(state):"当前等级为：LV"+state.level()+"\n\n目前您可领取的时长为："+ServerGrowth.duration(ServerGrowth.available(server))+"（SVIP）\n\n领取后本月额度归零，每月刷新，未领取不累计。");
        Button claim=dialog.findViewById(android.R.id.button1);claim.setEnabled(state!=null&&!busy&&(server==null||ServerGrowth.available(server)>0));
        claim.setText(busy?"领取中…":server!=null&&ServerGrowth.available(server)==0?"已领取":"领取");
    }
    private static String description(LocalGrowth.State state) {
        String level=state==null?"暂不可用":"LV"+state.level();
        String duration=state==null?"暂不可用":HOURS[state.level()-1]+"小时（SVIP）";
        return "当前等级为："+level+"\n\n目前您可领取的时长为："+duration+"\n\n"+MembershipGrowthUi.benefitDescription(1);
    }
    private MonthlyTimeDialog() { }
}
