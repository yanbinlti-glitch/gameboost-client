package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.content.Intent;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;
import org.json.*;

/** Account-bound route drawer using the existing route and latency contracts. */
final class RouteSheet implements AutoCloseable {
    private final Activity host;private final Runnable selected;private final MotionDialog dialog;
    private final LinearLayout body,rows;private final TextView notice;
    private final ScrollView scroll;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService reads=Executors.newSingleThreadExecutor(),probes=Executors.newFixedThreadPool(3);
    private final String owner;private JSONArray nodes=new JSONArray();private boolean closed,loading;
    private int generation;private final Runnable tick=new Runnable(){public void run(){if(closed)return;load();handler.postDelayed(this,5000);}};
    RouteSheet(Activity host,Runnable selected){this.host=host;this.selected=selected;owner=AccountClient.email(host);dialog=new MotionDialog(host){@Override int windowAnimationStyle(){return R.style.GameBoost_RouteSheetMotion;}};dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        body=new SheetPanel();body.setTag("route_sheet_panel");body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(18),dp(9),dp(18),dp(22));body.setBackground(GlassStyle.surface(host,28,GlassStyle.NORMAL));
        View handle=new View(host);handle.setBackground(GlassStyle.gradient(host,5,new int[]{ThemePalette.current().line,ThemePalette.current().line},0,0));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(44),dp(4));hp.gravity=Gravity.CENTER;hp.bottomMargin=dp(15);body.addView(handle,hp);
        LinearLayout heading=new LinearLayout(host);heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(SoftUi.text(host,"切换线路",22,ThemePalette.current().text,true),new LinearLayout.LayoutParams(0,-2,1));TextView all=SoftUi.text(host,"全部线路 ›",14,ThemePalette.current().accent,true);all.setGravity(Gravity.CENTER);all.setMinHeight(dp(48));all.setOnClickListener(v->{close();host.startActivity(new Intent(host,RoutesActivity.class));});heading.addView(all);body.addView(heading);
        notice=SoftUi.text(host,"正在读取线路…",13,ThemePalette.current().muted,false);notice.setPadding(0,dp(12),0,dp(12));rows=new LinearLayout(host);rows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout contents=new LinearLayout(host);contents.setOrientation(LinearLayout.VERTICAL);contents.addView(notice);contents.addView(rows);scroll=new ElasticScrollView(host);scroll.setTag("route_sheet_viewport");scroll.setVerticalScrollBarEnabled(false);scroll.addView(contents);body.addView(scroll,new LinearLayout.LayoutParams(-1,viewportHeight()));dialog.setContentView(body);dialog.setOnDismissListener(d->close());
    }
    void show(){if(closed||dialog.isShowing())return;Window w=dialog.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);WindowManager.LayoutParams lp=w.getAttributes();lp.gravity=Gravity.BOTTOM;lp.width=-1;lp.height=-2;lp.dimAmount=.28f;w.setAttributes(lp);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);body.setOnApplyWindowInsetsListener((v,insets)->{v.setPadding(dp(18)+insets.getSystemWindowInsetLeft(),dp(9),dp(18)+insets.getSystemWindowInsetRight(),dp(22)+insets.getSystemWindowInsetBottom());return insets;});body.requestApplyInsets();}dialog.show();body.requestApplyInsets();handler.post(tick);
    }
    private int viewportHeight(){return Math.min(dp(360),host.getResources().getDisplayMetrics().heightPixels/2);}
    @android.annotation.SuppressLint("ViewConstructor") // Private Java-only panel measures its fixed viewport before the first frame.
    private final class SheetPanel extends LinearLayout {
        SheetPanel(){super(host);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            if(scroll==null){super.onMeasure(widthSpec,heightSpec);return;}
            int wanted=viewportHeight();scroll.getLayoutParams().height=wanted;super.onMeasure(widthSpec,heightSpec);
            int fixed=getPaddingTop()+getPaddingBottom();
            for(int i=0;i<getChildCount();i++){View child=getChildAt(i);if(child==scroll||child.getVisibility()==GONE)continue;LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)child.getLayoutParams();fixed+=child.getMeasuredHeight()+lp.topMargin+lp.bottomMargin;}
            int limit=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?host.getResources().getDisplayMetrics().heightPixels:MeasureSpec.getSize(heightSpec);
            int bounded=Math.max(0,Math.min(wanted,limit-fixed));
            if(bounded!=wanted){scroll.getLayoutParams().height=bounded;super.onMeasure(widthSpec,heightSpec);}
        }
    }
    private int dp(float n){return SoftUi.dp(host,n);}
    private boolean valid(){return !closed&&!host.isDestroyed()&&!host.isFinishing()&&owner.equals(AccountClient.email(host));}
    private void load(){if(!valid()){close();return;}if(!AccountClient.logged(host)){notice.setText("登录后自动获取你的线路");return;}if(loading)return;loading=true;reads.execute(()->{try{JSONArray result=AccountClient.call(host,"/api/customer/nodes?latency=1&transport=kcp",null).getJSONArray("nodes");host.runOnUiThread(()->{loading=false;if(valid())render(result);});}catch(Exception e){host.runOnUiThread(()->{loading=false;if(valid())notice.setText("读取失败，请稍后重试或查看全部线路");});}});}
    void render(JSONArray result){nodes=result;int revision=++generation;rows.removeAllViews();notice.setVisibility(result.length()==0?View.VISIBLE:View.GONE);notice.setText("暂无分配线路");
        for(int i=0;i<result.length();i++){JSONObject node=result.optJSONObject(i);if(node==null)continue;boolean checked=node.optString("id").equals(AccountClient.selected(host));boolean locked=node.optBoolean("locked");
            if (checked) AccountClient.refreshSelectedRouteName(host, node);
            DeviceClient.RouteLoad load=DeviceClient.RouteLoad.of(node);
            String noticeText=DeviceClient.routeNotice(node);boolean usable=noticeText.isEmpty();
            LinearLayout row=new LinearLayout(host);row.setTag("sheet_route:"+node.optString("id"));row.setSelected(checked);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(12),dp(12),dp(12));row.setMinimumHeight(dp(66));row.setBackground(checked?GlassStyle.surface(host,16,GlassStyle.SELECTED):GlassStyle.inset(host,16));row.addView(new FlagView(host,node.optString("name")),new LinearLayout.LayoutParams(dp(32),dp(32)));
            LinearLayout words=new LinearLayout(host);words.setOrientation(LinearLayout.VERTICAL);words.setPadding(dp(10),0,dp(8),0);words.addView(SoftUi.text(host,FlagView.name(node.optString("name")),15,ThemePalette.current().text,true));TextView latency=SoftUi.text(host,usable?"延迟待检测":"已选择",12,ThemePalette.current().muted,false);latency.setPadding(0,dp(4),0,0);if (usable || checked) words.addView(latency);
            row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            boolean full="已满".equals(noticeText);
            if ((usable || full) && load != DeviceClient.RouteLoad.UNKNOWN) {
                if(full)row.addView(SoftUi.text(host,noticeText,14,ThemePalette.ERROR,false));
                row.addView(new RouteLoadIcon(host,load),new LinearLayout.LayoutParams(dp(24),dp(20)));
            } else {
                String mark=usable?(checked?"✓":"可用"):noticeText;
                int color=usable?ThemePalette.current().accent:
                    node.optBoolean("maintenance")?ThemePalette.WARNING:
                    DeviceClient.ingressBlocked(node)?ThemePalette.ERROR:ThemePalette.current().muted;
                row.addView(SoftUi.text(host,mark,14,color,false));
            }
            row.setOnClickListener(v->choose(node,result));row.setContentDescription(node.optString("name")+(checked?"，已选择":"")+(!usable&&!full?"，"+noticeText:load.label==0?"":"，"+host.getString(load.label)));row.setFocusable(true);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(9);rows.addView(row,rp);
            String addr=node.optString("latency_host");Network network=NetworkPaths.underlying(host);if(usable&&!locked&&!addr.isEmpty()&&network!=null)probes.execute(()->{int ms=RouteLatencyProbe.measure(network,addr);host.runOnUiThread(()->{if(valid()&&revision==generation&&network.equals(NetworkPaths.underlying(host)))latency.setText(ms>0?ms+" ms · 可用":"暂无响应");});});
        }
    }
    private void choose(JSONObject node,JSONArray shown){if(!valid()||shown!=nodes)return;if(node.optBoolean("maintenance")||node.optBoolean("disabled")||node.optBoolean("no_nodes")){notice.setText(DeviceClient.routeNotice(node));notice.setVisibility(View.VISIBLE);return;}if(DeviceClient.RouteLoad.of(node)==DeviceClient.RouteLoad.FULL){DeviceClient.RouteLoad.warnFull(host);return;}if(node.optBoolean("locked")){host.startActivity(new Intent(host,MembershipActivity.class));close();return;}if(!node.optBoolean("usable")||DeviceClient.ingressBlocked(node)){notice.setText("该线路暂不可用，请选择其他线路");notice.setVisibility(View.VISIBLE);return;}if(node.optString("id").equals(AccountClient.selected(host))){close();return;}
        Runnable apply=()->{if(!valid()||shown!=nodes)return;try{if(TunnelService.status().active())TunnelService.disconnect(host);AccountClient.select(host,node);close();selected.run();}catch(Exception e){notice.setText("切换失败，请重试");notice.setVisibility(View.VISIBLE);}};
        if(TunnelService.status().active())new PaletteDialogBuilder(host).setTitle("切换线路？").setMessage("将停止当前加速，切换后可重新连接").setNegativeButton("取消",null).setPositiveButton("停止并切换",(d,w)->apply.run()).show();else apply.run();
    }
    @Override public void close(){if(closed)return;closed=true;generation++;handler.removeCallbacksAndMessages(null);reads.shutdownNow();probes.shutdownNow();dialog.dismissImmediately();}
}
