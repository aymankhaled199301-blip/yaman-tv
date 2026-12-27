package pp.ua.yamanclean;

/**
 * ملف Switcher: منطق التنقل بين سيرفرات القناة. كل سيرفر له مهلة 15 ثانية (DEADLINE_MS)؛ ما ينتقل للتالي إلا إذا فشل فشلاً فعلياً أو انتهت المهلة بدون أول إطار، وإذا فشلت كل السيرفرات تظهر حالة الخطأ.
 */

final class Switcher {
    enum Phase {IDLE, CONNECTING, BUFFERING, PLAYING, PAUSED, ERROR, ENDED}
    final static long DEADLINE_MS=15000;
    Phase phase=Phase.IDLE;
    int index=-1, count=0;
    long attempt=0, startAt=0;
    boolean drawn=false;
    void choose(int i,int size,long now){if(i<0||i>=size)throw new IllegalArgumentException("source index");count=size;begin(i,now);}
    private void begin(int i,long now){index=i;attempt++;startAt=now;drawn=false;phase=Phase.CONNECTING;}
    boolean firstFrame(long token){if(token!=attempt||phase!=Phase.CONNECTING)return false;drawn=true;phase=Phase.PLAYING;return true;}
    boolean onError(long token,long now){if(token!=attempt||phase==Phase.ERROR||phase==Phase.IDLE||phase==Phase.ENDED)return false;if(index+1<count){begin(index+1,now);return true;}attempt++;phase=Phase.ERROR;return true;}
    boolean timeout(long token,long now){return token==attempt&&!drawn&&phase==Phase.CONNECTING&&now-startAt>=DEADLINE_MS&&onError(token,now);}
    void onBuffer(long token,boolean waiting,boolean playing){if(token!=attempt||!drawn||phase==Phase.ENDED)return;phase=waiting?Phase.BUFFERING:playing?Phase.PLAYING:Phase.PAUSED;}
    void end(long token){if(token==attempt){phase=Phase.ENDED;attempt++;}}
    void clear(){attempt++;phase=Phase.IDLE;index=-1;count=0;drawn=false;}
}
