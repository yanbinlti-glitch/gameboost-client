package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.widget.LinearLayout;
import org.json.JSONArray;
import org.json.JSONObject;

/** Customer-owned closure requests and progress, independent of membership. */
public final class ClosureActivity extends ClientActivity {
    private String owner;private LinearLayout rows;
    private final AnnouncementPoller poller=new AnnouncementPoller(this,this::load);
    @Override public void onCreate(Bundle state){super.onCreate(state);owner=AccountClient.email(this);page("账号注销");rows=column();content.addView(rows);pullToRefresh(this::load);if(!AccountClient.logged(this)){finish();return;}draw(AccountCache.read(this,owner,"closure").optJSONArray("items"));}
    @Override protected void onResume(){super.onResume();if(!owner.equals(AccountClient.email(this))){finish();return;}load();poller.start();}
    @Override protected void onPause(){poller.stop();super.onPause();}
    private void load(){refresh(()->AccountClient.callForAccount(this,owner,"/api/customer/closure-request",null),result->{if(!owner.equals(AccountClient.email(this))){finish();return;}JSONObject data=(JSONObject)result;try{AccountCache.write(this,owner,"closure",data);}catch(Exception ignored){}draw(data.optJSONArray("items"));});}
    private void draw(JSONArray items){
        rows.removeAllViews();boolean pending=false;
        rows.addView(label("申请注销前请处理剩余付费权益、订单和退款。审批通过后账号关闭，登录会话失效，必要交易及审计记录保留。",14,ThemePalette.current().muted,false));gap(rows,16);
        if(items!=null)for(int i=0;i<items.length();i++){JSONObject item=items.optJSONObject(i);if(item==null)continue;String state=item.optString("status"),id=item.optString("id");boolean waiting="requested".equals(state);pending|=waiting;
            LinearLayout card=card();String title=switch(state){case "requested"->"等待审核";case "approved"->"已通过";case "rejected"->"未通过";case "cancelled"->"已撤回";default->"状态待确认";};card.addView(label(title,17,ThemePalette.current().text,true));gap(card,8);card.addView(label("申请时间："+new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.CHINA).format(new java.util.Date((long)(item.optDouble("created_at")*1000))),13,ThemePalette.current().muted,false));
            String note=item.optString("operator_note","");if(!note.isBlank()&&!note.equals("null")){gap(card,8);card.addView(label("处理说明："+note,14,ThemePalette.current().text,false));}
            if(waiting){gap(card,12);button(card,"撤回申请",ThemePalette.current().accent,()->confirm("撤回注销申请？","撤回后账号和会员权益保持当前状态。",()->write("/api/customer/closure-request/"+android.net.Uri.encode(id)+"/cancel",new JSONObject())));}
            rows.addView(card);gap(rows,14);
        }
        if(!pending)button(rows,"申请注销账号",ThemePalette.ERROR,()->confirm("提交注销申请？","审批通过后关闭账号并放弃剩余赠送权益，必要交易及审计记录保留。",()->{try{write("/api/customer/closure-request",AccountClient.data("reason","用户申请注销并同意处理剩余赠送权益","forfeit_gifts",true));}catch(Exception e){error(e);}}));
    }
    private void write(String path,JSONObject body){async(()->AccountClient.callForAccount(this,owner,path,body),result->{if(owner.equals(AccountClient.email(this)))load();else finish();});}
}
