package net.edvhabeth.homelightscreensaver;

import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.Date;

final class JellyfinDisplay {
    private static final String[] LEGACY_ENTITIES = {"media_player.davegage_shield_8", "media_player.davegage_shield_9", "media_player.davegage_shield_6", "media_player.davegage_shield_7"};
    private static final String DISCOVERY_TEMPLATE = "{% set ns = namespace(ids=[]) %}{% for s in expand(integration_entities('jellyfin')) if s.entity_id.startswith('media_player.') %}{% if s.name | lower == 'davegage shield' or s.entity_id is match('^media_player[.]davegage_shield(_[0-9]+)?
    private final SharedPreferences prefs;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private static final long HOLD_MS=30000L;
    private static final long FADE_MS=2000L;
    // Worker publishes one immutable snapshot; the UI alone controls the fade.
    private static final class Playback {
        final Frame frame;
        final long missingSince;
        Playback(Frame frame,long missingSince) {this.frame=frame;this.missingSince=missingSince;}
    }
    private volatile Playback playback=new Playback(null,-1);
    private Frame displayed;
    private long frozenAt=-1;
    private float fromAlpha=0f,targetAlpha=0f;
    private long transitionStart=0L;
    private float alphaAt(long now) {
        float t=Math.max(0f,Math.min(1f,(now-transitionStart)/(float)FADE_MS));
        t=t*t*(3f-2f*t);
        return fromAlpha+(targetAlpha-fromAlpha)*t;
    }
    private void markMissing() {
        Playback old=playback;
        if(old.frame!=null&&old.missingSince<0)
            playback=new Playback(old.frame,SystemClock.elapsedRealtime());
    }
    private String cachedUrl = "";
    private Bitmap cachedBitmap;
    private int cachedColor = Color.rgb(125,170,205);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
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
    void close() { worker.shutdownNow(); playback=new Playback(null,-1); }
    private void poll() {
        String base=prefs.getString("ha_url",MainActivity.DEFAULT_HA_URL);
        String token=prefs.getString("ha_token","");
        if(base.isEmpty()||token.isEmpty()) { playback=new Playback(null,-1); return; }
        try {
            refreshEntities(base,token);
            JSONObject active=null;
            for(String entity:entities) {
                try {
                    JSONObject state=new JSONObject(new String(read(base+"/api/states/"+entity,token,262144),StandardCharsets.UTF_8));
                    String s=state.optString("state");
                    if("playing".equals(s)) {active=state;break;}
                    if("paused".equals(s)&&active==null) active=state;
                } catch(Exception ignored) {}
            }
            if(active==null) {markMissing();return;}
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
            if(title.isEmpty()||"null".equals(title)) {markMissing();return;}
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
                        if(bm!=null) {
                            cachedColor=accent(bm);
                            cachedBitmap=blurredBackground(bm);
                            if(cachedBitmap!=bm) bm.recycle();
                            cachedUrl=imageUrl;
                        }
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
            playback=new Playback(new Frame(title,sub,episode,paused,pos,dur,image,image==null?Color.rgb(125,170,205):cachedColor),-1);
        } catch(Exception ignored) {markMissing();}
    }
    private static byte[] read(String url,String token,int max) throws Exception {
        return read(url,token,max,null);
    }
    private static byte[] read(String url,String token,int max,byte[] body) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(2500);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Authorization","Bearer "+token);
        try {
            if(body!=null) {
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/json");
                c.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=c.getOutputStream()) {out.write(body);}
            }
            if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] b=new byte[8192];int n;
                while((n=in.read(b))!=-1) {if(out.size()+n>max) throw new IOException("Response too large");out.write(b,0,n);}
                return out.toByteArray();
            }
        } finally {c.disconnect();}
    }
    // Blur once per new artwork on the background worker, never per screen redraw.
    private static Bitmap blurredBackground(Bitmap source) {
        float factor=160f/Math.max(source.getWidth(),source.getHeight());
        int w=Math.max(1,Math.round(source.getWidth()*factor));
        int h=Math.max(1,Math.round(source.getHeight()*factor));
        Bitmap small=Bitmap.createScaledBitmap(source,w,h,true);
        int[] pixels=new int[w*h], temp=new int[w*h];
        small.getPixels(pixels,0,w,0,0,w,h);
        if(small!=source) small.recycle();
        int radius=Math.max(2,Math.round(Math.min(w,h)*.085f));
        for(int pass=0;pass<3;pass++) {
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int r=0,g=0,b=0;
                for(int k=-radius;k<=radius;k++) {
                    int c=pixels[y*w+Math.max(0,Math.min(w-1,x+k))];
                    r+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);
                }
                int n=2*radius+1;
                temp[y*w+x]=Color.rgb(r/n,g/n,b/n);
            }
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int r=0,g=0,b=0;
                for(int k=-radius;k<=radius;k++) {
                    int c=temp[Math.max(0,Math.min(h-1,y+k))*w+x];
                    r+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);
                }
                int n=2*radius+1;
                pixels[y*w+x]=Color.rgb(r/n,g/n,b/n);
            }
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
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
        p.setShader(null);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        p.setTextSize(size);
        float measured=p.measureText(s);
        if(measured>max&&measured>0)p.setTextSize(Math.max(size*.55f,size*max/measured));
        if(p.measureText(s)>max) s=android.text.TextUtils.ellipsize(s,new android.text.TextPaint(p),max,android.text.TextUtils.TruncateAt.END).toString();
        p.setShadowLayer(5,0,2,Color.BLACK);
        c.drawText(s,x,y,p);
        p.clearShadowLayer();
    }
    private String time(double seconds) {
        long s=Math.max(0,(long)seconds);
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    // Draw over the original clock. Alpha compositing fades both views at once.
    // Returns a suitable redraw interval; full-speed only during transitions.
    long draw(Canvas c,int w,int h) {
        long now=SystemClock.elapsedRealtime();
        Playback snapshot=playback;
        Frame current=snapshot.frame;
        long missing=snapshot.missingSince;
        // Bound stale data even if the network worker is blocked.
        if(current!=null&&missing<0&&now-current.received>6000)
            missing=current.received+6000;
        boolean show=current!=null&&(missing<0||now-missing<HOLD_MS);
        if(show) {
            displayed=current;
            frozenAt=missing;
        } else if(displayed!=null&&frozenAt<0) {
            frozenAt=missing>=0?missing:now;
        }
        float desired=show?1f:0f;
        if(desired!=targetAlpha) {
            fromAlpha=alphaAt(now);
            targetAlpha=desired;
            transitionStart=now;
        }
        float alpha=alphaAt(now);
        if(alpha<=0f&&targetAlpha==0f) {
            displayed=null;
            return 50L;
        }
        if(displayed!=null&&alpha>0f) {
            int layer=-1;
            if(alpha<1f) layer=c.saveLayerAlpha(0f,0f,w,h,Math.round(alpha*255));
            drawMedia(c,w,h,displayed,now,frozenAt);
            if(layer!=-1)c.restoreToCount(layer);
        }
        return now-transitionStart<FADE_MS?33L:250L;
    }

    private void drawMedia(Canvas c,int w,int h,Frame f,long now,long freezeAt) {
        float size=Math.min(w,h);
        c.drawColor(Color.BLACK);
        if(f.cover!=null) {
            // Center crop fills every pixel, with no black bars or distorted aspect ratio.
            float scale=Math.max((float)w/f.cover.getWidth(),(float)h/f.cover.getHeight());
            float bw=f.cover.getWidth()*scale,bh=f.cover.getHeight()*scale;
            p.setShader(null);p.setColor(Color.WHITE);
            c.drawBitmap(f.cover,null,new RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),p);
            p.setColor(0x87000000);
            c.drawRect(0,0,w,h,p);
        } else {
            int dark=Color.rgb(Color.red(f.accent)/7,Color.green(f.accent)/7,Color.blue(f.accent)/7);
            p.setShader(new LinearGradient(0,0,w,h,Color.BLACK,dark,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
        }
        float pad=size*.055f;
        p.setShader(null);p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        p.setTextSize(size*.095f);
        p.setShadowLayer(5,0,2,Color.BLACK);
        c.drawText(clockFormat.format(new Date()),w-pad,pad-p.ascent(),p);
        p.clearShadowLayer();

        boolean hasEpisode=!f.episode.isEmpty();
        float cx=w/2f, max=w*.92f;
        float statusY=h/2f-(hasEpisode?.25f:.185f)*size;
        text(c,f.paused?"PAUSIERT  ·  JELLYFIN":"WIEDERGABE  ·  JELLYFIN",cx,statusY,max,size*.044f,Color.WHITE,true);
        float titleY=statusY+size*.165f;
        text(c,f.title,cx,titleY,max,size*.148f,f.accent,true);
        float lastY=titleY;
        if(!f.sub.isEmpty()) {
            lastY=titleY+size*.085f;
            text(c,f.sub,cx,lastY,max,size*.059f,Color.WHITE,false);
        }
        if(hasEpisode) {
            lastY+=size*.105f;
            text(c,f.episode,cx,lastY,max,size*.085f,Color.WHITE,true);
        }
        if(f.duration>0) {
            float width=Math.min(w*.78f,size*1.6f),left=cx-width/2,right=cx+width/2;
            float y=lastY+size*.078f;
            double pos=f.position+(f.paused?0:Math.max(0,(freezeAt>=0?freezeAt:now)-f.received)/1000.0);
            pos=Math.max(0,Math.min(f.duration,pos));
            float thick=size*.013f;
            p.setColor(0x66ffffff);c.drawRoundRect(left,y,right,y+thick,thick,thick,p);
            p.setColor(f.accent);c.drawRoundRect(left,y,left+(float)(width*pos/f.duration),y+thick,thick,thick,p);
            text(c,time(pos)+"  /  "+time(f.duration),cx,y+size*.077f,max,size*.050f,Color.WHITE,false);
        }
    }
}
) %}{% set ns.ids = ns.ids + [s.entity_id] %}{% endif %}{% endfor %}{{ ns.ids | to_json }}";
    private String[] entities=LEGACY_ENTITIES;
    private long nextDiscovery=0;
    private String discoveryBase="", discoveryToken="";

    static String[] discover(String base,String token) throws Exception {
        byte[] body=new JSONObject().put("template",DISCOVERY_TEMPLATE).toString().getBytes(StandardCharsets.UTF_8);
        JSONArray result=new JSONArray(new String(read(base+"/api/template",token,65536,body),StandardCharsets.UTF_8));
        List<String> ids=new ArrayList<>();
        for(int i=0;i<result.length();i++) {
            String id=result.getString(i);
            if(id.matches("media_player[.][a-z0-9_]+")&&!ids.contains(id)) ids.add(id);
        }
        return ids.toArray(new String[0]);
    }

    private void refreshEntities(String base,String token) {
        long now=SystemClock.elapsedRealtime();
        if(!base.equals(discoveryBase)||!token.equals(discoveryToken)) {
            discoveryBase=base;discoveryToken=token;nextDiscovery=0;
            entities=LEGACY_ENTITIES;
        }
        if(now<nextDiscovery)return;
        try {
            entities=discover(base,token);
        } catch(Exception ignored) {
            // Keep the last working entity list if discovery is temporarily unavailable.
        }
        nextDiscovery=SystemClock.elapsedRealtime()+15000;
    }
    private final SharedPreferences prefs;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private static final long HOLD_MS=30000L;
    private static final long FADE_MS=2000L;
    // Worker publishes one immutable snapshot; the UI alone controls the fade.
    private static final class Playback {
        final Frame frame;
        final long missingSince;
        Playback(Frame frame,long missingSince) {this.frame=frame;this.missingSince=missingSince;}
    }
    private volatile Playback playback=new Playback(null,-1);
    private Frame displayed;
    private long frozenAt=-1;
    private float fromAlpha=0f,targetAlpha=0f;
    private long transitionStart=0L;
    private float alphaAt(long now) {
        float t=Math.max(0f,Math.min(1f,(now-transitionStart)/(float)FADE_MS));
        t=t*t*(3f-2f*t);
        return fromAlpha+(targetAlpha-fromAlpha)*t;
    }
    private void markMissing() {
        Playback old=playback;
        if(old.frame!=null&&old.missingSince<0)
            playback=new Playback(old.frame,SystemClock.elapsedRealtime());
    }
    private String cachedUrl = "";
    private Bitmap cachedBitmap;
    private int cachedColor = Color.rgb(125,170,205);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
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
    void close() { worker.shutdownNow(); playback=new Playback(null,-1); }
    private void poll() {
        String base=prefs.getString("ha_url",MainActivity.DEFAULT_HA_URL);
        String token=prefs.getString("ha_token","");
        if(base.isEmpty()||token.isEmpty()) { playback=new Playback(null,-1); return; }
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
            if(active==null) {markMissing();return;}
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
            if(title.isEmpty()||"null".equals(title)) {markMissing();return;}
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
                        if(bm!=null) {
                            cachedColor=accent(bm);
                            cachedBitmap=blurredBackground(bm);
                            if(cachedBitmap!=bm) bm.recycle();
                            cachedUrl=imageUrl;
                        }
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
            playback=new Playback(new Frame(title,sub,episode,paused,pos,dur,image,image==null?Color.rgb(125,170,205):cachedColor),-1);
        } catch(Exception ignored) {markMissing();}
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
    // Blur once per new artwork on the background worker, never per screen redraw.
    private static Bitmap blurredBackground(Bitmap source) {
        float factor=160f/Math.max(source.getWidth(),source.getHeight());
        int w=Math.max(1,Math.round(source.getWidth()*factor));
        int h=Math.max(1,Math.round(source.getHeight()*factor));
        Bitmap small=Bitmap.createScaledBitmap(source,w,h,true);
        int[] pixels=new int[w*h], temp=new int[w*h];
        small.getPixels(pixels,0,w,0,0,w,h);
        if(small!=source) small.recycle();
        int radius=Math.max(2,Math.round(Math.min(w,h)*.085f));
        for(int pass=0;pass<3;pass++) {
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int r=0,g=0,b=0;
                for(int k=-radius;k<=radius;k++) {
                    int c=pixels[y*w+Math.max(0,Math.min(w-1,x+k))];
                    r+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);
                }
                int n=2*radius+1;
                temp[y*w+x]=Color.rgb(r/n,g/n,b/n);
            }
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int r=0,g=0,b=0;
                for(int k=-radius;k<=radius;k++) {
                    int c=temp[Math.max(0,Math.min(h-1,y+k))*w+x];
                    r+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);
                }
                int n=2*radius+1;
                pixels[y*w+x]=Color.rgb(r/n,g/n,b/n);
            }
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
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
        p.setShader(null);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        p.setTextSize(size);
        float measured=p.measureText(s);
        if(measured>max&&measured>0)p.setTextSize(Math.max(size*.55f,size*max/measured));
        if(p.measureText(s)>max) s=android.text.TextUtils.ellipsize(s,new android.text.TextPaint(p),max,android.text.TextUtils.TruncateAt.END).toString();
        p.setShadowLayer(5,0,2,Color.BLACK);
        c.drawText(s,x,y,p);
        p.clearShadowLayer();
    }
    private String time(double seconds) {
        long s=Math.max(0,(long)seconds);
        return s>=3600?String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60):String.format(Locale.ROOT,"%d:%02d",s/60,s%60);
    }
    // Draw over the original clock. Alpha compositing fades both views at once.
    // Returns a suitable redraw interval; full-speed only during transitions.
    long draw(Canvas c,int w,int h) {
        long now=SystemClock.elapsedRealtime();
        Playback snapshot=playback;
        Frame current=snapshot.frame;
        long missing=snapshot.missingSince;
        // Bound stale data even if the network worker is blocked.
        if(current!=null&&missing<0&&now-current.received>6000)
            missing=current.received+6000;
        boolean show=current!=null&&(missing<0||now-missing<HOLD_MS);
        if(show) {
            displayed=current;
            frozenAt=missing;
        } else if(displayed!=null&&frozenAt<0) {
            frozenAt=missing>=0?missing:now;
        }
        float desired=show?1f:0f;
        if(desired!=targetAlpha) {
            fromAlpha=alphaAt(now);
            targetAlpha=desired;
            transitionStart=now;
        }
        float alpha=alphaAt(now);
        if(alpha<=0f&&targetAlpha==0f) {
            displayed=null;
            return 50L;
        }
        if(displayed!=null&&alpha>0f) {
            int layer=-1;
            if(alpha<1f) layer=c.saveLayerAlpha(0f,0f,w,h,Math.round(alpha*255));
            drawMedia(c,w,h,displayed,now,frozenAt);
            if(layer!=-1)c.restoreToCount(layer);
        }
        return now-transitionStart<FADE_MS?33L:250L;
    }

    private void drawMedia(Canvas c,int w,int h,Frame f,long now,long freezeAt) {
        float size=Math.min(w,h);
        c.drawColor(Color.BLACK);
        if(f.cover!=null) {
            // Center crop fills every pixel, with no black bars or distorted aspect ratio.
            float scale=Math.max((float)w/f.cover.getWidth(),(float)h/f.cover.getHeight());
            float bw=f.cover.getWidth()*scale,bh=f.cover.getHeight()*scale;
            p.setShader(null);p.setColor(Color.WHITE);
            c.drawBitmap(f.cover,null,new RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),p);
            p.setColor(0x87000000);
            c.drawRect(0,0,w,h,p);
        } else {
            int dark=Color.rgb(Color.red(f.accent)/7,Color.green(f.accent)/7,Color.blue(f.accent)/7);
            p.setShader(new LinearGradient(0,0,w,h,Color.BLACK,dark,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
        }
        float pad=size*.055f;
        p.setShader(null);p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.RIGHT);
        p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        p.setTextSize(size*.095f);
        p.setShadowLayer(5,0,2,Color.BLACK);
        c.drawText(clockFormat.format(new Date()),w-pad,pad-p.ascent(),p);
        p.clearShadowLayer();

        boolean hasEpisode=!f.episode.isEmpty();
        float cx=w/2f, max=w*.92f;
        float statusY=h/2f-(hasEpisode?.25f:.185f)*size;
        text(c,f.paused?"PAUSIERT  ·  JELLYFIN":"WIEDERGABE  ·  JELLYFIN",cx,statusY,max,size*.044f,Color.WHITE,true);
        float titleY=statusY+size*.165f;
        text(c,f.title,cx,titleY,max,size*.148f,f.accent,true);
        float lastY=titleY;
        if(!f.sub.isEmpty()) {
            lastY=titleY+size*.085f;
            text(c,f.sub,cx,lastY,max,size*.059f,Color.WHITE,false);
        }
        if(hasEpisode) {
            lastY+=size*.105f;
            text(c,f.episode,cx,lastY,max,size*.085f,Color.WHITE,true);
        }
        if(f.duration>0) {
            float width=Math.min(w*.78f,size*1.6f),left=cx-width/2,right=cx+width/2;
            float y=lastY+size*.078f;
            double pos=f.position+(f.paused?0:Math.max(0,(freezeAt>=0?freezeAt:now)-f.received)/1000.0);
            pos=Math.max(0,Math.min(f.duration,pos));
            float thick=size*.013f;
            p.setColor(0x66ffffff);c.drawRoundRect(left,y,right,y+thick,thick,thick,p);
            p.setColor(f.accent);c.drawRoundRect(left,y,left+(float)(width*pos/f.duration),y+thick,thick,thick,p);
            text(c,time(pos)+"  /  "+time(f.duration),cx,y+size*.077f,max,size*.050f,Color.WHITE,false);
        }
    }
}
