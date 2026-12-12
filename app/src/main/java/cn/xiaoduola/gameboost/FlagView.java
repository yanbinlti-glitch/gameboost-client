package cn.xiaoduola.gameboost;
import android.content.Context;
import android.graphics.*;
import android.view.View;
/** Crisp round flags, independent of emoji/font availability. */
final class FlagView extends View {
    private final Path clip=new Path();
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final String code;
    public FlagView(Context c){this(c,"");}
    FlagView(Context c,String name){super(c);code=country(name);setContentDescription("线路国旗 "+code);}
    static String country(String name){if(name==null)return "";int[] cp=name.codePoints().toArray();if(cp.length>=2&&cp[0]>=0x1F1E6&&cp[0]<=0x1F1FF&&cp[1]>=0x1F1E6&&cp[1]<=0x1F1FF)return ""+(char)('A'+cp[0]-0x1F1E6)+(char)('A'+cp[1]-0x1F1E6);String[] words={"印度尼西亚","印尼","香港","新加坡","日本","美国","韩国","台湾","英国","德国","法国"},codes={"ID","ID","HK","SG","JP","US","KR","TW","GB","DE","FR"};for(int i=0;i<words.length;i++)if(name.contains(words[i]))return codes[i];return "";}
    static String name(String name){if(name==null)return "未选择线路";int[] cp=name.codePoints().toArray();return cp.length>=2&&cp[0]>=0x1F1E6&&cp[0]<=0x1F1FF&&cp[1]>=0x1F1E6&&cp[1]<=0x1F1FF?name.substring(4).trim():name;}
    @Override protected void onDraw(Canvas c){float size=Math.min(getWidth(),getHeight());c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/36,size/36);clip.reset();clip.addCircle(18,18,17.5f,Path.Direction.CW);c.clipPath(clip);fill(c,0xFFFFFFFF,0,0,36,36);
        switch(code){case "ID":fill(c,0xFFDC1837,0,0,36,18);break;case "JP":p.setColor(0xFFBB1235);c.drawCircle(18,18,8,p);break;
            case "HK":fill(c,0xFFDF1A20,0,0,36,36);p.setColor(Color.WHITE);for(int i=0;i<5;i++){c.save();c.rotate(i*72,18,18);c.drawOval(16,8,22,19,p);c.restore();}break;
            case "SG":fill(c,0xFFE3223B,0,0,36,18);p.setColor(Color.WHITE);c.drawCircle(11,9,6,p);p.setColor(0xFFE3223B);c.drawCircle(13,8,5,p);p.setColor(Color.WHITE);for(int i=0;i<5;i++)c.drawCircle(21+(float)Math.sin(i*1.257)*3,9+(float)Math.cos(i*1.257)*3,.8f,p);break;
            case "DE":fill(c,0xFF20242B,0,0,36,12);fill(c,0xFFD02B35,0,12,36,24);fill(c,0xFFF5C540,0,24,36,36);break;
            case "FR":fill(c,0xFF2855A6,0,0,12,36);fill(c,0xFFDE3745,24,0,36,36);break;
            case "US":for(int i=0;i<13;i+=2)fill(c,0xFFC53949,0,i*36f/13,36,(i+1)*36f/13);fill(c,0xFF334B86,0,0,19,20);p.setColor(Color.WHITE);for(int y=4;y<19;y+=4)for(int x=3;x<18;x+=4)c.drawCircle(x,y,.7f,p);break;
            case "TW":fill(c,0xFFDF263C,0,0,36,36);fill(c,0xFF244FAD,0,0,20,20);p.setColor(Color.WHITE);c.drawCircle(10,10,5,p);break;
            case "GB":fill(c,0xFF254580,0,0,36,36);p.setColor(Color.WHITE);p.setStrokeWidth(7);c.drawLine(0,0,36,36,p);c.drawLine(36,0,0,36,p);fill(c,Color.WHITE,13,0,23,36);fill(c,Color.WHITE,0,13,36,23);fill(c,0xFFD53247,15,0,21,36);fill(c,0xFFD53247,0,15,36,21);break;
            case "KR":p.setColor(0xFFD93148);c.drawArc(9,9,27,27,180,180,true,p);p.setColor(0xFF356BB8);c.drawArc(9,9,27,27,0,180,true,p);break;
            default:fill(c,ThemePalette.current().inset,0,0,36,36);p.setColor(ThemePalette.current().muted);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);c.drawCircle(18,18,11,p);c.drawOval(13,7,23,29,p);c.drawLine(7,18,29,18,p);p.setStyle(Paint.Style.FILL);
        }c.restore();}
    private void fill(Canvas c,int color,float a,float b,float d,float e){p.setColor(color);c.drawRect(a,b,d,e,p);}
}
