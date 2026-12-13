package net.edvhabeth.homelightscreensaver;
final class EpisodeTitlesTest {
    private static void check(String series,String raw,String expected) {
        String actual=EpisodeTitles.clean(series,raw);
        if(!expected.equals(actual))throw new AssertionError(raw+" => "+actual+" (expected "+expected+")");
    }
    public static void main(String[] args) {
        check("Die Pinguine aus Madagascar","dpam-s01e00","");
        check("Die Pinguine aus Madagascar","Blitz und weg","Blitz und weg");
        check("Archer","Der Maulwurf","Der Maulwurf");
        check("Shin Chan","Shin.Shan.001-1.Fett for fun","Fett for fun");
        check("Shin Chan","Shin.Chan.S01E02.Fett.for.fun.1080p.mkv","Fett for fun");
        check("Archer","Archer.S01E01.1080p.WEB-DL.x264","");
        check("Archer","Archer","");
        check("Archer","Pilot","Pilot");
        check("Archer","Mr. X","Mr. X");
        check("Archer","1984","1984");
        check("Archer","null","");
        System.out.println("Episode title tests passed");
    }
}
