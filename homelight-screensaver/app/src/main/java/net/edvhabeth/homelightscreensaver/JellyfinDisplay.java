package net.edvhabeth.homelightscreensaver;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.Locale;

final class JellyfinDisplay {
    private static final String[] ENTITIES = {"media_player.davegage_shield_6", "media_player.davegage_shield_7"};
    private final SharedPreferences prefs;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private volatile Frame frame;
    private String cachedUrl = "";
    private Bitmap cachedBitmap;
    private int cachedColor = Color.rgb(125,170,205);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final class Frame {
        final String title, sub, episode;
        final boolean paused;
        final double position, duration;
        final long received;
        final Bitmap cover;
        final int accent;
        Frame(String title,String sub,String episode,boolean paused,double position,double duration,Bitmap cover,int accent) {
            this.title=title;this.sub=sub;this.episode=episode;this.paused=paused;
            this.position=position;this.duration=duration;this.cover=cover;this.accent=accent;
            this.received=SystemClock.elapsedRealtime();
        }
    }
    JellyfinDisplay(SharedPreferences prefs) { this.prefs=prefs; }
    void start() { worker.scheduleWithFixedDelay(this::poll,0,3,TimeUnit.SECONDS); }
    void close() { worker.shutdownNow(); frame=null; }
    private void poll() {
        String base=prefs.getString("ha_url","");
        String token=prefs.getString("ha_token","");
        if(base.isEmpty()||token.isEmpty()) { frame=null; return; }
        try {
            JSONObject active=null;
            for(String entity:ENTITIES) {
                try {
                    JSONObject state=new JSONObject(new String(read(base+"/api/states/"+entity,token,262144),StandardCharsets.UTF_8));
                    String s=state.optString("state");
                    if("playing".equals(s)) {active=state;break;}
                    if("paused".equals(s)&&active==null) active=state;
                } catch(Exception ignored) {}
            }
            if(active==null) {frame=null;return;}
            JSONObject a=active.getJSONObject("attributes");
            String title=a.optString("media_series_title","").trim();
            String item=a.optString("media_title","").trim();
            String sub="",episode="";
            if(title.isEmpty()||"null".equals(title)) title=item;
            else {
                if(a.has("media_season")&&!a.isNull("media_season")) sub="Staffel "+a.optString("media_season");
                if(a.has("media_episode")&&!a.isNull("media_episode")) sub+=(sub.isEmpty()?"":"  ·  ")+"Folge "+a.optString("media_episode");
                episode=item;
            }
            if(title.isEmpty()||"null".equals(title)) {frame=null;return;}
            String path=a.optString("entity_picture","");
            if(path.startsWith("/api/media_player_proxy/")) {
                String imageUrl=base+path;
                if(!imageUrl.equals(cachedUrl)||cachedBitmap==null) {
                    try {
                        byte[] bytes=read(imageUrl,token,8388608);
                        BitmapFactory.Options opts=new BitmapFactory.Options();
                        opts.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                        int sample=1;
                        while(Math.max(opts.outWidth,opts.outHeight)/sample>1200) sample*=2;
                        opts.inJustDecodeBounds=false;opts.inSampleSize=sample;
                        Bitmap bm=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                        if(bm!=null) {cachedBitmap=bm;cachedUrl=imageUrl;cachedColor=accent(bm);}
                    } catch(Exception ignored) {}
                }
            }
            Bitmap image=(base+path).equals(cachedUrl)?cachedBitmap:null;
            boolean paused="paused".equals(active.optString("state"));
            double pos=a.optDouble("media_position",0), dur=a.optDouble("media_duration",0);
            if(!paused) try {
                long millis=java.time.Instant.parse(a.optString("media_position_updated_at")).toEpochMilli();
                pos+=Math.max(0,Math.min(30,(System.currentTimeMillis()-millis)/1000.0));
            } catch(Exception ignored) {}
            frame=new Frame(title,sub,episode,paused,pos,dur,image,image==null?Color.rgb(125,170,205):cachedColor);
        } catch(Exception ignored) {frame=null;}
    }
    private static byte[] read(String url,String token,int max) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(2500);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Authorization","Bearer "+token);
        try {
            if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1) {if(out.size()+n>max) throw new IOException("Response too large");out.write(b,0,n);}
                return out.toByteArray();
            }
        } finally {c.disconnect();}
    }
    private static int accent(Bitmap b) {
        long r=0,g=0,bl=0,n=0;
        for(int y=0;y<12;y++) for(int x=0;x<12;x++) {
            int c=b.getPixel(x*(b.getWidth()-1)/11,y*(b.getHeight()-1)/11);
            int rr=Color.red(c),gg=Color.green(c),bb=Color.blue(c);
            if(Math.max(rr,Math.max(gg,bb))-Math.min(rr,Math.min(gg,bb))<35)continue;
            if(Math.max(rr,Math.max(gg,bb))<65)continue;
            r+=rr;g+=gg;bl+=bb;n++;
        }
        if(n==0)return Color.rgb(180,190,205);
        float[] hsv=new float[3];Color.RGBToHSV((int)(r/n),(int)(g/n),(int)(bl/n),hsv);
        hsv[1]=Math.min(.65f,Math.max(.35f,hsv[1]));hsv[2]=.95f;
        return Color.HSVToColor(hsv);
    }
    private void text(Canvas c,String s,float x,float y,float max,float size,int color,boolean bold) {
        p.setShader(null);p.setColor(color);p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        p.setTextSize(size);
        float measured=p.measureText(s);
        if(measured>max&&measured>0)p.setTextSize(Math.max(size*.55f,size*max/measured));
        if(p.measureText(s)>max) s=android.text.TextUtils.ellipsize(s,new android.text.TextPaint(p),max,android.text.TextUtils.TruncateAt.END).toString();
        c.drawText(s,x,y,p);
    }
    private String time(double seconds) {
        long s=Math.max(0,(long)seconds);
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    boolean draw(Canvas c,int w,int h) {
        Frame f=frame;
        if(f==null||SystemClock.elapsedRealtime()-f.received>15000)return false;
        int dark=Color.rgb(Color.red(f.accent)/7,Color.green(f.accent)/7,Color.blue(f.accent)/7);
        p.setShader(new LinearGradient(0,0,w,h,Color.BLACK,dark,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);p.setShader(null);
        float pad=Math.min(w,h)*.07f;
        boolean landscape=w>=h;
        float left=pad, right=landscape?w*.54f-pad:w-pad, top=landscape?h*.23f:h*.62f;
        float size=Math.min(w,h);
        if(f.cover!=null) {
            float aw=landscape?w*.46f-pad*1.2f:w-pad*2;
            float ah=landscape?h-pad*2:h*.52f;
            float scale=Math.min(aw/f.cover.getWidth(),ah/f.cover.getHeight());
            float bw=f.cover.getWidth()*scale,bh=f.cover.getHeight()*scale;
            float x=landscape?w*.54f+(aw-bw)/2:(w-bw)/2;
            float y=landscape?(h-bh)/2:pad*.5f+(ah-bh)/2;
            p.setColor(Color.WHITE);
            c.drawBitmap(f.cover,null,new RectF(x,y,x+bw,y+bh),p);
        }
        float width=right-left;
        text(c,f.paused?"PAUSIERT  ·  JELLYFIN":"WIEDERGABE  ·  JELLYFIN",left,top,width,size*.028f,f.accent,true);
        text(c,f.title,left,top+size*.095f,width,size*.073f,f.accent,true);
        text(c,f.sub,left,top+size*.15f,width,size*.034f,Color.LTGRAY,false);
        text(c,f.episode,left,top+size*.215f,width,size*.047f,Color.WHITE,true);
        float y=top+size*.265f;
        if(f.duration>0) {
            double pos=f.position+(f.paused?0:(SystemClock.elapsedRealtime()-f.received)/1000.0);
            pos=Math.max(0,Math.min(f.duration,pos));
            p.setColor(Color.rgb(65,65,65));c.drawRoundRect(left,y,right,y+size*.007f,size*.005f,size*.005f,p);
            p.setColor(f.accent);c.drawRoundRect(left,y,left+(float)(width*pos/f.duration),y+size*.007f,size*.005f,size*.005f,p);
            text(c,time(pos)+"  /  "+time(f.duration),left,y+size*.047f,width,size*.031f,Color.LTGRAY,false);
        }
        return true;
    }
}
