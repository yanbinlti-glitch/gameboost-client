package cn.xiaoduola.gameboost;

import android.content.Context;
import android.view.Gravity;
import android.widget.TextView;
import org.json.JSONObject;

/** Announcement-only typography and metadata; the global material and motion stay unchanged. */
final class AnnouncementUi {
    private AnnouncementUi(){}

    static TextView pinned(Context context){
        ThemePalette palette=ThemePalette.current();
        TextView label=SoftUi.text(context,"置顶",11,palette.accent,true);
        label.setTag("announcement_pinned");label.setSingleLine(true);label.setGravity(Gravity.CENTER);
        label.setPadding(SoftUi.dp(context,8),SoftUi.dp(context,4),SoftUi.dp(context,8),SoftUi.dp(context,4));
        int fill=ThemePalette.mix(palette.surface,palette.accent,palette.dark?.20f:.10f);
        label.setBackground(GlassStyle.gradient(context,7,new int[]{fill,fill},0,0));
        return label;
    }
    static String summary(JSONObject item){return item.optString("body").replaceAll("[\\s\\u00a0]+"," ").trim();}
    static String date(JSONObject item,boolean detailed){
        double seconds=item.optDouble("starts_at",item.optDouble("created_at",0));
        if(!Double.isFinite(seconds)||seconds<=0)return "";
        return new java.text.SimpleDateFormat(detailed?"yyyy-MM-dd HH:mm":"MM-dd",java.util.Locale.CHINA)
                .format(new java.util.Date((long)(seconds*1000)));
    }
}
