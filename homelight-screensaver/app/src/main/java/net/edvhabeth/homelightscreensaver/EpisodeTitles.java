package net.edvhabeth.homelightscreensaver;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only clean recognizable file naming schemes; leave human-readable titles alone. */
final class EpisodeTitles {
    private static final Pattern SEASON_EPISODE=Pattern.compile("(?i)^(?:.*[ ._-])?s\\d{1,3}[ ._-]*e\\d{1,3}(?:[ ._-]*e\\d{1,3})?(?:[ ._-]+(.+))?$");
    private static final Pattern NUMBERED=Pattern.compile("^.+?[._]\\d{2,4}-\\d{1,3}[._ ]+(.+)$");
    private static final Pattern EXTENSION=Pattern.compile("(?i)\\.(mkv|mp4|avi|m4v|mov|wmv|ts|webm)$");
    private static final Pattern RELEASE=Pattern.compile("(?i)(?:^|[ ._-])(?:480p|720p|1080p|2160p|4k|web[ ._-]?dl|webrip|bluray|bdrip|hdtv|x26[45]|h26[45]|hevc|avc|german|dubbed|remux)(?:$|[ ._-])");
    static String clean(String series,String raw) {
        if(raw==null)return "";
        String t=raw.trim();
        if(t.isEmpty()||"null".equalsIgnoreCase(t)||t.equalsIgnoreCase(series))return "";
        String stem=EXTENSION.matcher(t).replaceFirst("");
        Matcher m=SEASON_EPISODE.matcher(stem);
        if(!m.matches())m=NUMBERED.matcher(stem);
        if(m.matches()) {
            String tail=m.group(1);
            if(tail==null)return "";
            Matcher release=RELEASE.matcher(tail);
            if(release.find())tail=tail.substring(0,release.start());
            tail=tail.replaceAll("[._]+"," ").replaceAll("\\s+"," ").trim();
            return tail.matches(".*\\p{L}.*")&&!tail.equalsIgnoreCase(series)?tail:"";
        }
        // A filename with an extension but no identifiable title is not a useful subtitle.
        if(!stem.equals(t))return "";
        return t;
    }
}
