package cn.xiaoduola.gameboost;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.*;
import android.text.*;
import org.json.*;
import java.util.*;
import java.util.function.*;

/** Continuous, customer-owned order history with month sections and a pinned search capsule. */
final class OrderTimeline implements AutoCloseable {
    private final ClientActivity host;private final LinearLayout list,groups;private final ScrollView scroll;private final String account;private final int pageVersion;
    private final Function<JSONObject,View> card;private final Predicate<JSONObject> shown;private final Consumer<JSONArray> changed;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LinkedHashMap<String,JSONObject> records=new LinkedHashMap<>();private final LinkedHashMap<String,Section> sections=new LinkedHashMap<>();
    private final Map<String,Boolean> folds=new HashMap<>(),searchFolds=new HashMap<>();
    private final EditText search;private final TextView fold,status,empty;private final ProgressBar progress;
    private String query="",cursor="";private boolean folded,searchFolded,more,initialized,inFlight,resetRequested,debouncing,blocked,closed;private int generation;
    private final Runnable bottomCheck=this::checkBottom;
    private final Runnable searchReady=()->{debouncing=false;if(active())request(false);};
    private final ViewTreeObserver.OnScrollChangedListener scrolling=this::scheduleBottom;
    private final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,or,ob)->scheduleBottom();
    OrderTimeline(ClientActivity host,LinearLayout list,Function<JSONObject,View> card,Predicate<JSONObject> shown,Consumer<JSONArray> changed,Bundle saved){
        this.host=host;this.list=list;this.card=card;this.shown=shown;this.changed=changed;account=AccountClient.email(host);pageVersion=host.renderVersion;scroll=(ScrollView)host.content.getParent();
        if(saved!=null&&account.equals(saved.getString("orders_account"))){query=saved.getString("orders_query","");folded=saved.getBoolean("orders_folded");restoreFolds(saved,"orders_closed",true);restoreFolds(saved,"orders_open",false);}
        fold=host.pageAction(folded?"展开":"折叠",this::toggleAll);fold.setTag("orders_fold_all");fold.setContentDescription("按月份全部折叠或展开订单");
        groups=host.column();groups.setClipChildren(false);groups.setClipToPadding(false);list.setClipChildren(false);list.setClipToPadding(false);list.addView(groups);
        empty=host.label("",14,ThemePalette.current().muted,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,host.dp(24),0,host.dp(24));empty.setVisibility(View.GONE);list.addView(empty);
        LinearLayout activity=horizontal();activity.setGravity(Gravity.CENTER);activity.setMinimumHeight(host.dp(48));progress=new ProgressBar(host);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ThemePalette.current().accent));activity.addView(progress,new LinearLayout.LayoutParams(host.dp(18),host.dp(18)));status=host.label("",13,ThemePalette.current().muted,false);status.setPadding(host.dp(10),0,host.dp(10),0);status.setGravity(Gravity.CENTER);status.setMinHeight(host.dp(48));status.setTag("orders_load_status");status.setOnClickListener(v->{if(blocked){blocked=false;request(!resetRequested&&initialized);}});activity.addView(status);list.addView(activity);
        LinearLayout footer=host.column();footer.setPadding(host.dp(16),host.dp(8),host.dp(16),host.dp(12));footer.setClipChildren(false);footer.setClipToPadding(false);
        LinearLayout capsule=horizontal();capsule.setTag("orders_search_bar");capsule.setGravity(Gravity.CENTER_VERTICAL);capsule.setPadding(host.dp(16),host.dp(4),host.dp(4),host.dp(4));capsule.setMinimumHeight(host.dp(54));capsule.setBackground(GlassStyle.surface(host,28,GlassStyle.NORMAL));GlassStyle.softShadow(capsule,6);
        View glyph=new SearchGlyph(host);glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);capsule.addView(glyph,new LinearLayout.LayoutParams(host.dp(24),host.dp(38)));
        search=new EditText(host);search.setTag("orders_search");search.setSingleLine(true);search.setSaveEnabled(false);search.setIncludeFontPadding(false);search.setTextSize(15);search.setTextColor(ThemePalette.current().text);search.setHintTextColor(ThemePalette.current().muted);search.setHint("搜索订单号、会员、月份");search.setContentDescription("搜索全部订单");search.setBackgroundColor(android.graphics.Color.TRANSPARENT);search.setPadding(host.dp(10),host.dp(8),0,host.dp(8));search.setMinHeight(host.dp(46));search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);search.setText(query);capsule.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        TextView clear=host.label("×",24,ThemePalette.current().muted,false);clear.setGravity(Gravity.CENTER);clear.setMinHeight(host.dp(48));clear.setMinWidth(host.dp(48));clear.setContentDescription("清空订单搜索");clear.setTag("orders_search_clear");clear.setVisibility(query.isEmpty()?View.GONE:View.VISIBLE);clear.setOnClickListener(v->search.setText(""));capsule.addView(clear,new LinearLayout.LayoutParams(host.dp(48),host.dp(48)));footer.addView(capsule,new LinearLayout.LayoutParams(-1,-2));host.fixedFooter(footer);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void afterTextChanged(Editable text){}public void onTextChanged(CharSequence s,int start,int before,int count){clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);String next=s.toString().trim();if(query.equals(next))return;query=next;generation++;resetRequested=true;initialized=false;blocked=false;cursor="";more=false;records.clear();searchFolds.clear();searchFolded=false;changed.accept(new JSONArray());render();scroll.scrollTo(0,0);main.removeCallbacks(searchReady);debouncing=true;updateStatus();main.postDelayed(searchReady,320);}});
        search.setOnEditorActionListener((v,action,event)->{if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;main.removeCallbacks(searchReady);debouncing=false;if(resetRequested&&!inFlight)request(false);return true;});
        scroll.getViewTreeObserver().addOnScrollChangedListener(scrolling);list.addOnLayoutChangeListener(layout);host.root.setFocusableInTouchMode(true);host.root.requestFocus();updateStatus();
    }
    private LinearLayout horizontal(){return new LinearLayout(host);}
    private void restoreFolds(Bundle saved,String name,boolean value){ArrayList<String> keys=saved.getStringArrayList(name);if(keys!=null)for(String key:keys)folds.put(key,value);}
    void save(Bundle state){state.putString("orders_account",account);state.putString("orders_query",search.getText().toString());state.putBoolean("orders_folded",folded);ArrayList<String> yes=new ArrayList<>(),no=new ArrayList<>();for(var entry:folds.entrySet())(entry.getValue()?yes:no).add(entry.getKey());state.putStringArrayList("orders_closed",yes);state.putStringArrayList("orders_open",no);}
    private boolean active(){return !closed&&!host.isFinishing()&&!host.isDestroyed()&&pageVersion==host.renderVersion&&list.getParent()==host.content&&account.equals(AccountClient.email(host));}
    void refresh(){if(!active()){host.finishPullRefresh();return;}generation++;resetRequested=true;blocked=false;debouncing=false;main.removeCallbacks(searchReady);if(!inFlight)request(false);}
    private void request(boolean append){
        if(!active()||!host.visible||inFlight||debouncing||host.busy||append&&(!more||cursor.isEmpty()))return;
        int revision=generation;String requested=query,after=append?cursor:"";inFlight=true;resetRequested=false;blocked=false;updateStatus();
        host.worker.execute(()->{JSONObject data=null;Exception error=null;try{String path="/api/customer/orders?search="+android.net.Uri.encode(requested)+(after.isEmpty()?"":"&before="+android.net.Uri.encode(after));data=AccountClient.callForAccount(host,account,path,null);}catch(Exception e){error=e;}JSONObject result=data;Exception failure=error;
            host.runOnUiThread(()->{inFlight=false;if(!active())return;if(revision!=generation){if(resetRequested&&!debouncing)request(false);return;}host.finishPullRefresh();
                if(failure!=null){blocked=true;resetRequested=!append;updateStatus();status.setText(append?"读取中断，轻点重试":"读取失败，轻点重试");return;}
                try{JSONArray rows=result.getJSONArray("orders");String next=result.optString("next_cursor","");boolean available=result.optBoolean("has_more");if(available&&(next.isEmpty()||next.equals(after)))throw new java.io.IOException("订单读取未前进");if(!append)records.clear();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);records.put(row.getString("id"),row);}cursor=next;more=available;initialized=true;blocked=false;changed.accept(snapshot());render();updateStatus();scheduleBottom();}
                catch(Exception e){blocked=true;resetRequested=!append;updateStatus();status.setText("订单读取未完成，轻点重试");}
            });
        });
    }
    JSONArray snapshot(){List<JSONObject> values=new ArrayList<>(records.values());values.sort((a,b)->{int time=Double.compare(at(b),at(a));return time!=0?time:b.optString("id").compareTo(a.optString("id"));});return new JSONArray(values);}
    void replace(JSONArray rows){records.clear();for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null)records.put(row.optString("id"),row);}initialized=true;render();updateStatus();scheduleBottom();}
    private static double at(JSONObject row){double at=row.optDouble("created_at");return Double.isFinite(at)&&at>0&&at<Long.MAX_VALUE/1000d?at:0;}
    static String month(JSONObject row){double at=at(row);if(at<=0)return "unknown";java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy-MM",Locale.CHINA);format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));return format.format(new Date((long)(at*1000)));}
    private String title(String key){if(key.equals("unknown"))return "时间待同步";return key.substring(0,4)+"年"+Integer.parseInt(key.substring(5))+"月";}
    private boolean collapsed(String key){return (query.isEmpty()?folds:searchFolds).getOrDefault(key,query.isEmpty()?folded:searchFolded);}
    private void toggleAll(){if(query.isEmpty()){folded=!folded;folds.clear();}else{searchFolded=!searchFolded;searchFolds.clear();}render();scheduleBottom();}
    private void render(){
        LinkedHashMap<String,List<JSONObject>> months=new LinkedHashMap<>();JSONArray values=snapshot();for(int i=0;i<values.length();i++){JSONObject row=values.optJSONObject(i);if(row!=null&&shown.test(row))months.computeIfAbsent(month(row),k->new ArrayList<>()).add(row);}
        Iterator<Map.Entry<String,Section>> old=sections.entrySet().iterator();while(old.hasNext()){var entry=old.next();if(!months.containsKey(entry.getKey())){groups.removeView(entry.getValue().root);old.remove();}}
        int index=0;for(var entry:months.entrySet()){Section section=sections.get(entry.getKey());if(section==null){section=new Section(entry.getKey());sections.put(entry.getKey(),section);}if(groups.getChildCount()<=index||groups.getChildAt(index)!=section.root){groups.removeView(section.root);groups.addView(section.root,index);}section.update(entry.getValue(),false);index++;}
        empty.setText(query.isEmpty()?"暂无订单":"没有匹配的订单");empty.setVisibility(months.isEmpty()&&initialized&&!more?View.VISIBLE:View.GONE);fold.setText((query.isEmpty()?folded:searchFolded)?"展开":"折叠");
    }
    private final class Section {
        final String key;final LinearLayout root,body,header;final View arrow;List<JSONObject> rows=new ArrayList<>();final List<String> rendered=new ArrayList<>();
        Section(String key){this.key=key;root=host.column();root.setClipChildren(false);root.setClipToPadding(false);root.setTag("orders_month_"+key);header=horizontal();header.setMinimumHeight(host.dp(52));header.setPadding(host.dp(2),host.dp(8),host.dp(2),host.dp(8));header.setGravity(Gravity.CENTER_VERTICAL);header.setTag("orders_month_toggle_"+key);header.addView(host.label(title(key),16,ThemePalette.current().text,true),new LinearLayout.LayoutParams(0,-2,1));arrow=new IconView(host,"chevron",ThemePalette.current().muted);header.addView(arrow,new LinearLayout.LayoutParams(host.dp(20),host.dp(20)));header.setFocusable(true);header.setOnClickListener(v->{(query.isEmpty()?folds:searchFolds).put(key,!collapsed(key));update(rows,true);scheduleBottom();});if(android.os.Build.VERSION.SDK_INT>=28)header.setAccessibilityHeading(true);root.addView(header);body=host.column();body.setClipChildren(false);body.setClipToPadding(false);root.addView(body);}
        void update(List<JSONObject> values,boolean animate){rows=values;boolean closed=collapsed(key);header.setContentDescription(title(key)+(closed?"，已折叠，点击展开":"，已展开，点击收起"));arrow.animate().cancel();if(animate&&UiMotion.enabled())arrow.animate().rotation(closed?0:90).setDuration(180).start();else arrow.setRotation(closed?0:90);
            if(closed){body.removeAllViews();rendered.clear();body.setVisibility(View.GONE);return;}body.setVisibility(View.VISIBLE);boolean prefix=rendered.size()<=values.size();for(int i=0;prefix&&i<rendered.size();i++)prefix=rendered.get(i).equals(values.get(i).toString());if(!prefix){body.removeAllViews();rendered.clear();}
            for(int i=rendered.size();i<values.size();i++){JSONObject row=values.get(i);body.addView(card.apply(row));host.gap(body,14);rendered.add(row.toString());}if(animate)UiMotion.enter(body);
        }
    }
    private void updateStatus(){progress.setVisibility(inFlight||debouncing?View.VISIBLE:View.GONE);status.setText(inFlight||debouncing?"正在读取…":blocked?"读取中断，轻点重试":initialized&&!more&&!records.isEmpty()?"已显示全部订单":"");status.setEnabled(blocked);}
    private void scheduleBottom(){main.removeCallbacks(bottomCheck);if(!closed)main.post(bottomCheck);}
    private void checkBottom(){if(!active()||!host.visible||host.busy||inFlight||debouncing||blocked||!initialized||!more)return;if(scroll.isLayoutRequested()||list.isLayoutRequested()||groups.isLayoutRequested())return;if(scroll.getChildCount()>0&&scroll.getHeight()>0&&scroll.getChildAt(0).getHeight()-scroll.getScrollY()-scroll.getHeight()<host.dp(220))request(true);}
    private static final class SearchGlyph extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        SearchGlyph(android.content.Context c){super(c);}
        @Override protected void onDraw(android.graphics.Canvas canvas){canvas.save();float side=Math.min(getWidth(),getHeight());canvas.translate((getWidth()-side)/2,(getHeight()-side)/2);canvas.scale(side/24,side/24);paint.setColor(ThemePalette.current().muted);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);canvas.drawCircle(10,10,6.5f,paint);canvas.drawLine(15,15,21,21,paint);canvas.restore();}
    }
    @Override public void close(){closed=true;generation++;main.removeCallbacksAndMessages(null);list.removeOnLayoutChangeListener(layout);if(scroll.getViewTreeObserver().isAlive())scroll.getViewTreeObserver().removeOnScrollChangedListener(scrolling);}
}
