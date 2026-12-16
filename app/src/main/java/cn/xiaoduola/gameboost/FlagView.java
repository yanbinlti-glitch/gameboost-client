package cn.xiaoduola.gameboost;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.*;
import android.util.LruCache;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
/** Crisp round flags, independent of emoji/font availability. */
final class FlagView extends View {
    private static final String FLAG_DIRECTORY = "route_flags";
    private static final LruCache<String, Bitmap> ARTWORK_CACHE = new LruCache<>(32);
    private static Set<String> artworkNames;

    private final Path clip=new Path();
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF artworkBounds = new RectF(0.5f, 0.5f, 35.5f, 35.5f);
    private String code;
    private Bitmap artwork;
    public FlagView(Context c){this(c,"");}
    FlagView(Context c,String name){super(c);setRoute(name);}
    void setRoute(String route) {
        String next = country(route);
        if (next.equals(code)) return;
        code = next;
        artwork = offlineArtwork(getContext().getAssets(), next);
        setContentDescription("线路国旗 " + code);
        invalidate();
    }
    private static Bitmap offlineArtwork(AssetManager assets, String code) {
        if (code.isEmpty()) return null;
        Bitmap cached = ARTWORK_CACHE.get(code);
        if (cached != null) return cached;
        String file = code.toLowerCase(Locale.ROOT) + ".png";
        try {
            if (artworkNames == null) {
                artworkNames = new HashSet<>(Arrays.asList(assets.list(FLAG_DIRECTORY)));
            }
            if (!artworkNames.contains(file)) return null;
            try (InputStream input = assets.open(FLAG_DIRECTORY + "/" + file)) {
                Bitmap bitmap = BitmapFactory.decodeStream(input);
                if (bitmap != null) ARTWORK_CACHE.put(code, bitmap);
                return bitmap;
            }
        } catch (IOException ignored) {
            return null;
        }
    }

    static String country(String name){if(name==null)return "";int[] cp=name.codePoints().toArray();if(cp.length>=2&&cp[0]>=0x1F1E6&&cp[0]<=0x1F1FF&&cp[1]>=0x1F1E6&&cp[1]<=0x1F1FF)return ""+(char)('A'+cp[0]-0x1F1E6)+(char)('A'+cp[1]-0x1F1E6);String[] words={"印度尼西亚","印尼","香港","菲律宾","新加坡","日本","美国","韩国","台湾","英国","德国","法国"},codes={"ID","ID","HK","PH","SG","JP","US","KR","TW","GB","DE","FR"};for(int i=0;i<words.length;i++)if(name.contains(words[i]))return codes[i];return "";}
    static String name(String name){if(name==null)return "未选择线路";int[] cp=name.codePoints().toArray();return cp.length>=2&&cp[0]>=0x1F1E6&&cp[0]<=0x1F1FF&&cp[1]>=0x1F1E6&&cp[1]<=0x1F1FF?name.substring(4).trim():name;}
    @Override protected void onDraw(Canvas c){float size=Math.min(getWidth(),getHeight());c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/36,size/36);clip.reset();clip.addCircle(18,18,17.5f,Path.Direction.CW);c.clipPath(clip);fill(c,0xFFFFFFFF,0,0,36,36);
        switch(code){case "ID":fill(c,0xFFDC1837,0,0,36,18);break;case "JP":p.setColor(0xFFBB1235);c.drawCircle(18,18,8,p);break;
            case "PH":drawPhilippines(c);break;
            case "HK":fill(c,0xFFDF1A20,0,0,36,36);p.setColor(Color.WHITE);for(int i=0;i<5;i++){c.save();c.rotate(i*72,18,18);c.drawOval(16,8,22,19,p);c.restore();}break;
            case "SG":fill(c,0xFFE3223B,0,0,36,18);p.setColor(Color.WHITE);c.drawCircle(11,9,6,p);p.setColor(0xFFE3223B);c.drawCircle(13,8,5,p);p.setColor(Color.WHITE);for(int i=0;i<5;i++)c.drawCircle(21+(float)Math.sin(i*1.257)*3,9+(float)Math.cos(i*1.257)*3,.8f,p);break;
            case "DE":fill(c,0xFF20242B,0,0,36,12);fill(c,0xFFD02B35,0,12,36,24);fill(c,0xFFF5C540,0,24,36,36);break;
            case "FR":fill(c,0xFF2855A6,0,0,12,36);fill(c,0xFFDE3745,24,0,36,36);break;
            case "US":for(int i=0;i<13;i+=2)fill(c,0xFFC53949,0,i*36f/13,36,(i+1)*36f/13);fill(c,0xFF334B86,0,0,19,20);p.setColor(Color.WHITE);for(int y=4;y<19;y+=4)for(int x=3;x<18;x+=4)c.drawCircle(x,y,.7f,p);break;
            case "TW":fill(c,0xFFDF263C,0,0,36,36);fill(c,0xFF244FAD,0,0,20,20);p.setColor(Color.WHITE);c.drawCircle(10,10,5,p);break;
            case "GB":fill(c,0xFF254580,0,0,36,36);p.setColor(Color.WHITE);p.setStrokeWidth(7);c.drawLine(0,0,36,36,p);c.drawLine(36,0,0,36,p);fill(c,Color.WHITE,13,0,23,36);fill(c,Color.WHITE,0,13,36,23);fill(c,0xFFD53247,15,0,21,36);fill(c,0xFFD53247,0,15,36,21);break;
            case "KR":p.setColor(0xFFD93148);c.drawArc(9,9,27,27,180,180,true,p);p.setColor(0xFF356BB8);c.drawArc(9,9,27,27,0,180,true,p);break;
            default:
                if (artwork != null) {
                    p.setColor(Color.WHITE);
                    c.drawBitmap(artwork, null, artworkBounds, p);
                    break;
                }
                fill(c,ThemePalette.current().inset,0,0,36,36);p.setColor(ThemePalette.current().muted);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);c.drawCircle(18,18,11,p);c.drawOval(13,7,23,29,p);c.drawLine(7,18,29,18,p);p.setStyle(Paint.Style.FILL);
        }c.restore();}
    private void drawPhilippines(Canvas canvas) {
        fill(canvas, 0xFF0038A8, 0, 0, 36, 18);
        fill(canvas, 0xFFCE1126, 0, 18, 36, 36);
        Path triangle = new Path();
        triangle.moveTo(0, 0);
        triangle.lineTo(23, 18);
        triangle.lineTo(0, 36);
        triangle.close();
        p.setColor(Color.WHITE);
        canvas.drawPath(triangle, p);
        p.setColor(0xFFF9B524);
        canvas.drawCircle(8, 18, 2.7f, p);
        canvas.drawCircle(5, 10, 1.1f, p);
        canvas.drawCircle(5, 26, 1.1f, p);
        canvas.drawCircle(18, 18, 1.1f, p);
    }
    private void fill(Canvas c,int color,float a,float b,float d,float e){p.setColor(color);c.drawRect(a,b,d,e,p);}
}
