package pp.ua.yamanclean;

/**
 * ملف CoolPalette: ألوان الواجهة (نهاري/ليلي) — لون التمييز والخلفية والنصوص.
 */

/** Each palette has both modes. Accent text and video highlights have separate contrast needs. */
enum CoolPalette {
    OCEAN("أزرق بحري","Ocean blue",0xff236580,0xff89d9f7,0xfff3f8fa,0xffe3eff3,0xffcfeaf3,0xff0b1722,0xff112635,0xff163747),
    TEAL("فيروزي","Teal",0xff1a665e,0xff80ded1,0xfff0f9f7,0xffe0f0eb,0xffcdeee5,0xff0b1b1b,0xff112a29,0xff183d39),
    IRIS("بنفسجي بارد","Cool violet",0xff594d91,0xffc3b6ff,0xfff8f5fc,0xffebe6f7,0xffe6dcfa,0xff171526,0xff241e39,0xff342a50),
    SLATE("رمادي مزرق","Blue gray",0xff455e7b,0xffb5cbe9,0xfff3f6fa,0xffe4eaf2,0xffd9e5f5,0xff141d27,0xff1e2a38,0xff2a3b50),
    YAMAN("ألوان شعار يمان","Yaman logo",0xff8a3916,0xffffa85c,0xfff2f8fc,0xffe0eff7,0xffcfe9f7,0xff0c1c2b,0xff122d41,0xff1b4059);
    final String ar,en;
    final int dayInk,highlight,dayBase,dayPanel,daySelection,nightBase,nightPanel,nightSelection;
    CoolPalette(String ar,String en,int dayInk,int highlight,int dayBase,int dayPanel,int daySelection,int nightBase,int nightPanel,int nightSelection){
        this.ar=ar;this.en=en;this.dayInk=dayInk;this.highlight=highlight;this.dayBase=dayBase;this.dayPanel=dayPanel;this.daySelection=daySelection;this.nightBase=nightBase;this.nightPanel=nightPanel;this.nightSelection=nightSelection;
    }
    String title(boolean english){return english?en:ar;}
    static CoolPalette load(String name){try{return valueOf(name);}catch(IllegalArgumentException|NullPointerException e){return OCEAN;}}
}
