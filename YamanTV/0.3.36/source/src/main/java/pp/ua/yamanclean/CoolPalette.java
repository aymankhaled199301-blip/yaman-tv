package pp.ua.yamanclean;

/**
 * ملف CoolPalette: ألوان التطبيق — ثيم واحد بألوان شعار يمان TV (كحلي + برتقالي الشعار)
 * مثل هوية تطبيق يمان FM، بوضعين نهاري وليلي.
 */

/** 0.3.35: ثيم واحد فقط بألوان الشعار. */
enum CoolPalette {
    YAMAN("ألوان شعار يمان","Yaman logo",
            0xffb4550f, // نهاراً: لون النص البرتقالي الغامق من الشعار
            0xffff9b3d, // ليلاً: برتقالي الشعار المضيء
            0xfff3f8fc, // خلفية نهارية فاتحة
            0xffe4eef8, // لوحة نهارية
            0xffd3e6f7, // تحديد نهاري
            0xff0b1c33, // خلفية ليلية كحلية غامقة
            0xff102858, // لوحة ليلية = كحلي الشعار
            0xff1b3d72  // تحديد ليلي
    );
    final String ar,en;
    final int dayInk,highlight,dayBase,dayPanel,daySelection,nightBase,nightPanel,nightSelection;
    CoolPalette(String ar,String en,int dayInk,int highlight,int dayBase,int dayPanel,int daySelection,int nightBase,int nightPanel,int nightSelection){
        this.ar=ar;this.en=en;this.dayInk=dayInk;this.highlight=highlight;this.dayBase=dayBase;this.dayPanel=dayPanel;this.daySelection=daySelection;this.nightBase=nightBase;this.nightPanel=nightPanel;this.nightSelection=nightSelection;
    }
    String title(boolean english){return english?en:ar;}
    /** 0.3.35: الثيم ثابت — أي قيمة محفوظة قديمة ترجع لثيم الشعار. */
    static CoolPalette load(String name){return YAMAN;}
}
