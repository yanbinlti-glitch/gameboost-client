package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Focused name editor; identity and persistence remain owned by AccountClient. */
public final class DeviceNameActivity extends ClientActivity {
    private String owner,localId,targetId,originalName;
    private EditText field;
    private View save;
    private boolean validOwner(){
        JSONObject state=AccountClient.state(this),account=state.optJSONObject("account");
        return account!=null&&owner!=null&&owner.equals(account.optString("email").trim().toLowerCase(Locale.ROOT))&&localId!=null&&localId.equals(state.optString("account_device_id"));
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);owner=getIntent().getStringExtra("device_owner");localId=getIntent().getStringExtra("local_id");targetId=getIntent().getStringExtra("device_id");
        JSONObject profile=AccountClient.state(this).optJSONObject("account_profile"),device=null;JSONArray devices=profile==null?null:profile.optJSONArray("devices");
        if(validOwner()&&devices!=null)for(int i=0;i<devices.length();i++){JSONObject row=devices.optJSONObject(i);if(row!=null&&row.optString("id").equals(targetId)&&row.optInt("enabled")==1){device=row;break;}}
        if(device==null){Toast.makeText(this,"设备信息已变化，请返回设备中心刷新",Toast.LENGTH_SHORT).show();finish();return;}
        originalName=device.optString("name","");page("");
        LinearLayout toolbar=(LinearLayout)root.findViewWithTag("floating_back").getParent();toolbar.removeAllViews();
        toolbar.addView(action(false,"取消修改",this::onBackPressed),new LinearLayout.LayoutParams(dp(48),dp(48)));toolbar.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));save=action(true,"保存设备名称",()->saveName(false));save.setTag("device_name_save");toolbar.addView(save,new LinearLayout.LayoutParams(dp(48),dp(48)));
        gap(content,12);TextView title=label("修改设备名称",28,ThemePalette.current().text,false);title.setTag("device_name_title");content.addView(title);gap(content,28);
        field=new EditText(this);field.setTag("device_name_input");field.setSaveEnabled(false);field.setSingleLine(true);field.setIncludeFontPadding(false);field.setTextSize(18);field.setTextColor(ThemePalette.current().text);field.setHintTextColor(ThemePalette.current().muted);field.setGravity(Gravity.CENTER_VERTICAL);field.setPadding(dp(14),dp(13),dp(14),dp(13));field.setMinHeight(dp(54));field.setBackground(GlassStyle.gradient(this,20,new int[]{ThemePalette.current().inset,ThemePalette.current().inset},ThemePalette.current().accent,1.5f));field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(DeviceDisplay.NAME_LIMIT*2)});field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);field.setImeOptions(EditorInfo.IME_ACTION_DONE);field.setContentDescription("设备名称，最多 "+DeviceDisplay.NAME_LIMIT+" 个字符");
        String draft=state!=null&&owner.equals(state.getString("name_owner"))&&targetId.equals(state.getString("name_target"))?state.getString("name_draft",originalName):originalName;field.setText(draft);field.setSelection(field.length());field.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_DONE){saveName(false);return true;}return false;});content.addView(field,new LinearLayout.LayoutParams(-1,-2));gap(content,14);
        TextView hint=label("设备名称用于在设备中心区分设备，修改后不会影响设备关联与加速连接。",13,ThemePalette.current().muted,false);content.addView(hint);
        if(!device.isNull("custom_name")){gap(content,16);TextView restore=label("恢复默认名称",14,ThemePalette.current().accent,false);restore.setTag("device_name_restore");restore.setMinHeight(dp(48));restore.setGravity(Gravity.CENTER_VERTICAL);restore.setOnClickListener(v->saveName(true));content.addView(restore);}
        field.requestFocus();field.post(()->{if(!isFinishing()&&!isDestroyed()){InputMethodManager keyboard=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(keyboard!=null)keyboard.showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);}});
    }
    private View action(boolean checked,String description,Runnable click){
        FrameLayout hit=new FrameLayout(this);hit.setContentDescription(description);hit.setFocusable(true);hit.setOnClickListener(v->click.run());hit.addView(new ActionIcon(checked),new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER));return hit;
    }
    private final class ActionIcon extends View {
        private final boolean checked;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ActionIcon(boolean checked){super(DeviceNameActivity.this);this.checked=checked;}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float unit=getWidth()/24f;canvas.save();canvas.scale(unit,unit);paint.setColor(ThemePalette.current().text);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(Paint.Cap.ROUND);if(checked){canvas.drawLine(3,13,9,19,paint);canvas.drawLine(9,19,21,4,paint);}else{canvas.drawLine(5,5,19,19,paint);canvas.drawLine(19,5,5,19,paint);}canvas.restore();}
    }
    private void saveName(boolean restore){
        if(busy)return;if(!validOwner()){finish();return;}
        String value=field.getText().toString().trim();if(!restore&&(value.isEmpty()||value.codePointCount(0,value.length())>DeviceDisplay.NAME_LIMIT)){field.setError("请输入 1～"+DeviceDisplay.NAME_LIMIT+" 个字符");return;}
        if(!restore&&value.equals(originalName)){setResult(RESULT_OK);finish();return;}
        field.setEnabled(false);save.setEnabled(false);save.setAlpha(.45f);
        async(()->AccountClient.renameDevice(this,owner,localId,targetId,restore?null:value),result->{if(!validOwner()){finish();return;}setResult(RESULT_OK,new Intent().putExtra("device_id",targetId));Toast.makeText(this,restore?"已恢复默认名称":"设备名称已保存",Toast.LENGTH_SHORT).show();finish();});
    }
    @Override void error(Exception failure){super.error(failure);if(field!=null)field.setEnabled(true);if(save!=null){save.setEnabled(true);save.setAlpha(1);}}
    @Override protected void onResume(){super.onResume();if(!validOwner())finish();}
    @Override public void onBackPressed(){if(busy){message.setText("正在保存，请稍候");return;}super.onBackPressed();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);if(field!=null){state.putString("name_owner",owner);state.putString("name_target",targetId);state.putString("name_draft",field.getText().toString());}}
}
