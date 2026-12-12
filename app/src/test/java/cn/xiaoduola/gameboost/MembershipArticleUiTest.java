package cn.xiaoduola.gameboost;

import android.content.Context;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MembershipArticleUiTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context context;
    @Before public void setup()throws Exception{fixture.reset();context=RuntimeEnvironment.getApplication();}
    @After public void cleanup(){fixture.restore();}
    private JSONObject article(String id,String heading,String text)throws Exception{return new JSONObject().put("revision",2).put("sections",new JSONArray().put(new JSONObject().put("id",id).put("heading",heading).put("text",text).put("heading_size",18)));}
    private void cache(JSONObject articles)throws Exception{JSONObject state=ReflectionHelpers.getStaticField(AccountClient.class,"cached");state.getJSONObject("account_profile").put("membership_articles",articles);}
    private String text(View root){String result=root instanceof TextView t?t.getText().toString():"";if(root instanceof ViewGroup g)for(int i=0;i<g.getChildCount();i++)result+="\n"+text(g.getChildAt(i));return result;}
    @Test public void allThreeNativePagesUsePublishedArticleText()throws Exception{
        cache(new JSONObject().put("growth",article("growth_rules_levels","【成长说明】","服务端成长正文，签到 +17经验"))
            .put("membership",article("membership_benefits_vip","【会员说明】","<b>这是纯文本</b>\n会员服务内容"))
            .put("level",article("level_benefits_lv3","LV3:","每月赠送时长：8小时\n卡密兑换加赠时长：12小时")));
        for(String mode:new String[]{"light","dark"}){
            ThemePalette.appearance(context,mode);
            try(var host=Robolectric.buildActivity(GrowthRulesActivity.class).create().start().visible()){assertTrue(text(host.get().content).contains("服务端成长正文，签到 +17经验"));assertNotNull(host.get().content.findViewWithTag("growth_rules_article"));}
            try(var host=Robolectric.buildActivity(MembershipBenefitsActivity.class).create().start().visible()){TextView body=host.get().content.findViewWithTag("membership_benefits_vip");assertEquals("<b>这是纯文本</b>\n会员服务内容",body.getText().toString());assertTrue(body.isTextSelectable());}
            try(var host=Robolectric.buildActivity(LevelBenefitsActivity.class).create().start().visible()){assertTrue(text(host.get().content).contains("每月赠送时长：8小时"));assertTrue(text(host.get().content).contains("加赠时长：12小时"));}
        }
    }
    @Test public void absentServerArticlesKeepExistingNativeFallback(){
        try(var host=Robolectric.buildActivity(MembershipBenefitsActivity.class).create().start().visible()){assertTrue(text(host.get().content).contains("【中转协议】"));assertTrue(text(host.get().content).contains("【不死鸟机制】"));}
    }
    @Test public void malformedArticleNeverLeavesHalfRenderedContent()throws Exception{
        JSONObject invalid=article("growth_rules_levels","错误内容","不能显示的前半段");invalid.getJSONArray("sections").put(new JSONObject().put("id","invalid").put("heading",123).put("text","bad"));cache(new JSONObject().put("growth",invalid));
        try(var host=Robolectric.buildActivity(GrowthRulesActivity.class).create().start().visible()){String content=text(host.get().content);assertFalse(content.contains("不能显示的前半段"));assertTrue(content.contains("LV2：累计200经验"));}
    }
    @Test public void oversizedArticleAndDuplicateSectionIdsUseFallback()throws Exception{
        JSONObject invalid=article("membership_benefits_vip","大段文字","x".repeat(12001));cache(new JSONObject().put("membership",invalid));
        try(var host=Robolectric.buildActivity(MembershipBenefitsActivity.class).create().start().visible()){assertTrue(text(host.get().content).contains("【会员权益】"));}
        JSONObject duplicate=article("growth_rules_levels","重复段落","test");duplicate.getJSONArray("sections").put(duplicate.getJSONArray("sections").getJSONObject(0));cache(new JSONObject().put("growth",duplicate));
        try(var host=Robolectric.buildActivity(GrowthRulesActivity.class).create().start().visible()){assertTrue(text(host.get().content).contains("LV2：累计200经验"));}
    }
}
