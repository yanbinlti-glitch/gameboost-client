package cn.xiaoduola.gameboost;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;

/** Searchable list of fonts actually available on this device, with native font previews. */
public final class FontSettingsActivity extends ClientActivity {
    private LinearLayout rows;
    private String query="";
    @Override public void onCreate(Bundle state){super.onCreate(state);if(state!=null)query=state.getString("font_query","");page("字体");rows=column();content.addView(rows);renderRows();
        LinearLayout footer=column();footer.setPadding(dp(16),dp(8),dp(16),dp(12));EditText search=new EditText(this);search.setTag("font_search");search.setHint("搜索字体");search.setSingleLine(true);search.setTextSize(16);search.setTextColor(ThemePalette.current().text);search.setHintTextColor(ThemePalette.current().muted);search.setPadding(dp(18),dp(12),dp(18),dp(12));search.setBackground(GlassStyle.surface(this,25,GlassStyle.NORMAL));GlassStyle.softShadow(search,4);search.setText(query);search.addTextChangedListener(new TextWatcher(){@Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}@Override public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();renderRows();}@Override public void afterTextChanged(Editable e){}});footer.addView(search);fixedFooter(footer);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void renderRows(){rows.removeAllViews();String selected=ThemePalette.current().options.font();boolean header=false;LinearLayout card=null;int count=0;
        for(UiTypography.Face face:UiTypography.faces()){
            if(!face.name().toLowerCase(java.util.Locale.ROOT).contains(query.toLowerCase(java.util.Locale.ROOT)))continue;
            if(count++>=80)break;
            if(card==null||!header&&!"default".equals(face.id())){if(!"default".equals(face.id())){gap(rows,24);TextView title=label("已安装字体",16,ThemePalette.current().muted,true);rows.addView(title);gap(rows,12);header=true;}card=column();card.setPadding(dp(14),0,dp(14),0);card.setBackground(GlassStyle.surface(this,24,GlassStyle.NORMAL));GlassStyle.softShadow(card,3);rows.addView(card);}
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(57));row.setPadding(dp(4),dp(12),dp(4),dp(12));row.setTag("font_option_"+face.id());row.setSelected(selected.equals(face.id()));TextView name=label(face.name(),19,ThemePalette.current().text,false);name.setTag("typeface_preview");name.setTypeface(UiTypography.type(face));row.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView check=label(selected.equals(face.id())?"✓":"",23,ThemePalette.current().accent,true);row.addView(check,new LinearLayout.LayoutParams(dp(26),-2));row.setContentDescription(face.name()+(selected.equals(face.id())?"，已选":""));row.setOnClickListener(v->{AppearanceSettings.put(this,"font",face.id());ThemeApplication.rendered(this);recreate();});UiMotion.bindPress(row);card.addView(row);
            View line=new View(this);line.setBackgroundColor(ThemePalette.current().line);card.addView(line,new LinearLayout.LayoutParams(-1,dp(.5f)));
        }
        if(count==0)rows.addView(label("未找到匹配字体",15,ThemePalette.current().muted,false));else if(count>80){gap(rows,12);rows.addView(label("请搜索以查看其他字体",12,ThemePalette.current().muted,false));}
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putString("font_query",query);super.onSaveInstanceState(out);}
}
