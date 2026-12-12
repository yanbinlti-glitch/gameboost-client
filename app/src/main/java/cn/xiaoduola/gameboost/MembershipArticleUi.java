package cn.xiaoduola.gameboost;

import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashSet;

/** Plain text from the platform, presented with the existing native article typography. */
final class MembershipArticleUi {
    static boolean render(ClientActivity host,String key,String tag){
        JSONObject profile=AccountClient.state(host).optJSONObject("account_profile"),articles=profile==null?null:profile.optJSONObject("membership_articles"),article=articles==null?null:articles.optJSONObject(key);
        JSONArray sections=article==null?null:article.optJSONArray("sections");
        if(sections==null||sections.length()<1||sections.length()>16)return false;
        int length=0;boolean any=false;HashSet<String> ids=new HashSet<>();
        for(int i=0;i<sections.length();i++){
            JSONObject section=sections.optJSONObject(i);if(section==null)return false;
            Object heading=section.opt("heading"),text=section.opt("text");String id=section.optString("id");
            if(!(heading instanceof String)||!(text instanceof String)||!id.matches("[a-z0-9_]{1,80}")||!ids.add(id))return false;
            length+=((String)heading).length()+((String)text).length();if(length>12000)return false;
            any|=!((String)heading).trim().isEmpty()||!((String)text).trim().isEmpty();
        }
        if(!any)return false;
        LinearLayout body=host.column();body.setTag(tag);body.setPadding(host.dp(4),host.dp(12),host.dp(4),0);host.content.addView(body);boolean first=true;
        for(int i=0;i<sections.length();i++){
            JSONObject section=sections.optJSONObject(i);String heading=section.optString("heading"),text=section.optString("text");if(heading.isEmpty()&&text.isEmpty())continue;
            if(!first)host.gap(body,key.equals("level")?(i==1?20:24):heading.isEmpty()?18:28);first=false;
            if(!heading.isEmpty()){int size=section.optInt("heading_size",18)==16?16:18;TextView title=host.label(heading,size,ThemePalette.current().text,true);body.addView(title,new LinearLayout.LayoutParams(-1,-2));if(!text.isEmpty())host.gap(body,key.equals("level")?8:12);}
            if(!text.isEmpty()){TextView paragraph=host.label(text,16,ThemePalette.current().text,false);paragraph.setTag(section.optString("id"));paragraph.setLineSpacing(host.dp(8),1);paragraph.setTextIsSelectable(true);body.addView(paragraph,new LinearLayout.LayoutParams(-1,-2));}
        }
        return true;
    }
    private MembershipArticleUi(){}
}
