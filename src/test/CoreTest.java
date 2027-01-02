import rymcraft.core.*;
import rymcraft.client.*;
import java.util.*;
public class CoreTest {
  static double[] grid(int n,double step,double jit,double off){Random r=new Random(3);double[] o=new double[n];for(int i=0;i<n;i++)o[i]=i*step+off+(r.nextDouble()-.5)*2*jit;return o;}
  static void ok(boolean b,String m){System.out.println((b?"ok   ":"FAIL ")+m);if(!b)bad++;} static int bad;
  /** Udawana Ollama: sprawdza format zapytania i to, że bez niej wynik się nie zmienia. */
  static void ai(Judge.Score g)throws Exception{
    var h=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);String[] got={""};
    h.createContext("/",e->{got[0]=new String(e.getRequestBody().readAllBytes(),"UTF-8");byte[] r=(e.getRequestURI().getPath().equals("/api/tags")?"{\"models\":[{\"name\":\"m1\"}]}":"{\"message\":{\"content\":\"{\\\"sense\\\":80,\\\"punchline\\\":120,\\\"comment\\\":\\\"Mocne!\\\"}\"}}").getBytes("UTF-8");e.sendResponseHeaders(200,r.length);e.getResponseBody().write(r);e.close();});
    h.start();var s=LocalAi.refine(g,"Oak","pl","http://127.0.0.1:"+h.getAddress().getPort(),"");h.stop(0);
    ok(s.sense()==80&&s.punch()==100&&s.comment().equals("Mocne!")&&got[0].contains("m1"),"ocena lokalnego modelu");
    ok(LocalAi.refine(g,"Oak","pl","http://127.0.0.1:1","").equals(g),"bez Ollamy wynik bez zmian");}
  public static void main(String[] x)throws Exception{
    ok(SoundTest.run(),"nagrania w pełnym paśmie");
    String good="Siedzę pod drzewem i rąbię to drewno wchodzę na bit i wygrywam na pewno siekiera w dłoni a w głowie mam plan każdy dąb pada kiedy wchodzę tu sam";
    String bad1="Dzisiaj rano poszedłem do sklepu po bułki potem spotkałem kolegę i rozmawialiśmy długo o pogodzie w Krakowie a wieczorem oglądałem telewizor";
    String en="I'm chopping this oak every day and night my axe is so sharp and it's shining bright you wanna take logs but you lost the fight go back to your cave and turn off the light";
    var topic=List.of("drew","drzew","dąb","siekier","oak","log","axe");
    double[] on=new double[40];{Random r=new Random(5);int k=0;for(int i=0;i<64&&k<40;i++)if(i%8!=3&&i%8!=6&&i%8!=7)on[k++]=i/6.0+.12+(r.nextDouble()-.5)*.05;}
    var g=Judge.judge(new Judge.Take(good,"pl",on,90,4),topic);System.out.println(g);
    var b=Judge.judge(new Judge.Take(bad1,"pl",on,90,4),topic);System.out.println(b);
    var e=Judge.judge(new Judge.Take(en,"en",on,90,4),topic);System.out.println(e);
    ai(g);
    ok(g.rhymes()>=50&&e.rhymes()>=50,"zwykłe rymy parzyste, pl i en");ok(b.rhymes()<=25,"proza bez rymów");
    ok(e.lines().get(0).endsWith("night")&&e.lines().get(3).endsWith("light"),"podział wersów");
    ok(Judge.judge(new Judge.Take("","pl",new double[0],90,4),topic).total()==0,"cisza = 0");
    var same="mam drewno mam drewno mam ".repeat(5);ok(Judge.judge(new Judge.Take(same,"pl",on,90,4),topic).rhymes()<40,"to samo słowo nie jest rymem");
    var sloppy=Judge.judge(new Judge.Take(good,"pl",grid(40,.265,0.13,.1),90,4),topic);
    System.out.println("flow równe "+g.flow()+" krzywe "+sloppy.flow());ok(g.flow()>sloppy.flow()+15,"flow odróżnia tempo");
    for(String[] p:new String[][]{{"pl","może","morze"},{"pl","chleb","sklep"},{"pl","drzewo","lewo"},{"pl","kamień","zamień"},{"pl","kot","samolot"},{"pl","stół","dom"},{"pl","piasek","diament"},{"en","stone","alone"},{"en","diamond","iron"},{"en","blue","through"},{"en","cave","wood"}})
      System.out.println(p[1]+"/"+p[2]+" "+Phonetics.rhyme(Phonetics.words(p[1],p[0]),Phonetics.words(p[2],p[0])));
    // synteza: impulsy "sylab" co 0.25 s
    float[] a=new float[16000*5];for(int k=0;k<16;k++)for(int i=0;i<2400;i++)a[8000+k*4000+i]+=(float)(.3*Math.sin(i*2*Math.PI*500/16000)*Math.sin(Math.PI*i/2400));
    var os=Audio.onsets(a);System.out.println(Arrays.toString(os));ok(os.length==16,"16 sylab: "+os.length);
    // słowa obowiązkowe: odmiana i drobne błędy rozpoznania przechodzą, podobne słowa nie
    List<String> oak=List.of("dąb","dęb","oak"),birch=List.of("brzoz","brzóz","birch"),stone=List.of("kamie","stone"),red=List.of("redston");
    ok(Words.says("Rąbię te dęby od rana","pl",oak)&&Words.says("stoję pod dębem","pl",oak)&&Words.says("to jest domp","pl",List.of("domb")),"dąb w odmianie");
    ok(Words.says("biała bżoza w lesie","pl",birch)&&Words.says("twarde kamienie","pl",stone)&&Words.says("czerwony red stone","pl",red),"błędy zapisu i słowo rozbite na dwa");
    ok(!Words.says("idę do domu z kolegą","pl",oak)&&!Words.says("mam plan na rano","pl",stone)&&!Words.says("brat burza","pl",birch),"bez nazwy nie zalicza");
    // rym wewnątrz zwrotki liczy się tak samo jak na końcu wersów, a wtrącenia na końcu go nie zasłaniają
    var inner=Judge.judge(new Judge.Take("Idę długo schodami tak patrzę w dół z rana płynę cicho wodami no i kopię ten diament co dnia","pl",on,90,4),topic);System.out.println(inner);
    ok(inner.comment().contains("schodami")||inner.rhymes()>=30,"rym zasłonięty wtrąceniem");
    ok(g.sense()==-1&&g.punch()==-1,"bez modelu nie ma oceny sensu");
    ok(Judge.strict(60,0)>60&&Judge.strict(60,1)==60&&Judge.strict(60,2)<60&&Judge.strict(0,2)==0&&Judge.strict(100,2)==100,"surowość");
    ok(Words.unloop("Na start dobry wers. Wchodzę na bit i gram. Wchodzę na bit i gram. Wchodzę na bit i gram.", "pl", 12).equals("Na start dobry wers. Wchodzę na bit i gram."),"pętla rozpoznawania ucięta");
    ok(Words.unloop("No i na pewno mam już dzisiaj nowy plan, a teraz na pewno mam już dzisiaj nowy plan","pl",16).equals("No i na pewno mam już dzisiaj nowy plan,"),"pętla z wtrąceniem ucięta");
    ok(Words.unloop("gramy dalej gramy dalej", "pl", 12).equals("gramy dalej gramy dalej"),"powtórzony refren zostaje, gdy mieści się w nagraniu");
    ok(Words.tidy("walczę o ten blog","pl").contains("blok")&&Words.tidy("idę do sobie","pl").contains("sobie"),"poprawki rozpoznania");
    for(String[] q:new String[][]{{"pl","diament"},{"pl","dąb"},{"pl","nether"},{"en","diamond"},{"en","oak"}}){var t=Rhymes.suggest(q[0],q[1]);System.out.println(q[1]+": "+t.rhymes()+" ~ "+t.near());ok(t.rhymes().size()+t.near().size()>=3,"podpowiedzi do "+q[1]);}
    ok(Words.saysWhole("noszę koronę","pl","korona")&&!Words.saysWhole("razem z wami","pl","raz"),"podany rym");
    for(String l:new String[]{"pl","en"}){Set<String> h=new HashSet<>();for(int i=0;i<40;i++)h.add(Words.hint(l,i));ok(h.size()==40,"różne rymy "+l);}
    // bity: ten sam numer i ziarno = ten sam dźwięk u każdego, właściwa długość, bez przesteru
    for(int i=0;i<Beats.ALL.size();i++){var z=Beats.ALL.get(i);float[] m=Beats.render(i,5,z.bpm(),4),k=Beats.render(i,5,z.bpm(),4);float pk=0;for(float v:m)pk=Math.max(pk,Math.abs(v));
      if(!Arrays.equals(m,k)||Math.abs(m.length/44100.0-5*240.0/z.bpm())>.01||pk>1||pk<.3||z.kick().length()!=32||z.snare().length()!=32||z.hat().length()!=32||z.bass().length()!=32||z.stabs().length()!=16)ok(false,"bit "+z.name());}
    System.out.println(bad==0?"ALL OK":bad+" FAILED");if(bad>0)System.exit(1);
  }
}
