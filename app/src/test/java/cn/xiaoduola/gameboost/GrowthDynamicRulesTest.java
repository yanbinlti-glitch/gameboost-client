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
public class GrowthDynamicRulesTest {
    private final MembershipVisualTest fixture=new MembershipVisualTest();private Context context;private JSONObject growth;
    @Before public void setup()throws Exception{
        fixture.reset();context=RuntimeEnvironment.getApplication();
        JSONObject rules=GrowthConfig.defaults().put("thresholds",new JSONArray("[0,10,20,30,40,50]")).put("checkin_xp",9).put("usage_minutes",3).put("usage_xp",11).put("vip_day_xp",7).put("svip_day_xp",13).put("monthly_hours",new JSONArray("[2,4,8,12,16,20]")).put("bonus_hours",new JSONArray("[0,1,2,3,4,5]"));
        growth=ServerGrowthFlowTest.snapshot().put("experience",35).put("level",4).put("rules",rules).put("redemption_bonus_seconds",10800);
        JSONObject store=ReflectionHelpers.getStaticField(AccountClient.class,"cached");store.getJSONObject("account_profile").put("growth",growth);
    }
    @After public void cleanup(){fixture.restore();}
    private String text(View root){String result=root instanceof TextView t?t.getText().toString():"";if(root instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)result+="\n"+text(group.getChildAt(i));return result;}
    @Test public void dynamicThresholdsDriveLevelNextAndProgress(){LocalGrowth.State state=ServerGrowth.parse(growth);assertNotNull(state);assertEquals(4,state.level());assertEquals(40,state.next());assertEquals(500,state.progress());}
    @Test public void membershipCardAndBonusUseServerValues()throws Exception{
        try(var host=Robolectric.buildActivity(MembershipActivity.class).create().start().visible()){
            MembershipActivity a=host.get();assertEquals("V4",((TextView)a.root.findViewWithTag("membership_growth_level")).getText().toString());assertTrue(text(a.root).contains("35 / 40 经验"));assertTrue(a.root.findViewWithTag("membership_growth_action").getContentDescription().toString().contains("9经验"));
            a.root.findViewWithTag("membership_growth_benefit_2").performClick();android.app.Dialog dialog=ReflectionHelpers.getField(a,"membershipPreview");assertTrue(text(dialog.getWindow().getDecorView()).contains("目前每次可增加时长：3小时"));
        }
    }
    @Test public void ruleAndBenefitArticlesUseSameServerSnapshot(){
        try(var host=Robolectric.buildActivity(GrowthRulesActivity.class).create().start().visible()){
            String content=text(host.get().content);assertTrue(content.contains("LV2：累计10经验"));assertTrue(content.contains("每日签到 +9经验"));assertTrue(content.contains("使用3分钟加速时长 +11经验"));assertTrue(content.contains("1天 +7经验"));assertTrue(content.contains("1天 +13经验"));
        }
        try(var host=Robolectric.buildActivity(LevelBenefitsActivity.class).create().start().visible()){
            String value=((TextView)host.get().content.findViewWithTag("level_benefits_lv3")).getText().toString();assertTrue(value.contains("每月赠送时长：8小时"));assertTrue(value.contains("卡密兑换加赠时长：2小时"));
        }
    }
    @Test public void incompleteRulesAreRejectedAndPendingTimeRemainsReadable()throws Exception{
        JSONObject invalid=new JSONObject(growth.toString()).put("rules",new JSONObject().put("thresholds",new JSONArray("[0,10,20,30,40,50]")));assertNull(ServerGrowth.parse(invalid));
        growth.put("remainder_ms",840000).put("accelerated_ms",840000);assertNotNull(ServerGrowth.parse(growth));
    }
}
