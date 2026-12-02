package berryboy.phone;
import berryboy.cheat.CheatList;
/** Session callback recorder, not an SDK/UI implementation. */
public final class PhoneCanvas {
    public volatile boolean loaded,closed;
    public volatile int frames,slots,generation;
    public volatile int firstFrameSample=-1;
    public volatile String message="",failure;
    public volatile String biosPath,romPath;
    synchronized void pathsOpened(String rom,String bios){romPath=rom;biosPath=bios;}
    synchronized void biosSelected(String url){biosPath=url;message="BIOS saved";}
    synchronized void biosFailed(String error){failure=error;}
    synchronized long paintedFrames(){return frames;}
    synchronized long beginPlaybackInterval(){return frames;}
    void awaitPresentation(){}
    synchronized void loaded(String title,CheatList cheats,String[] values,boolean persistent,int generation){this.generation=generation;loaded=true;}
    synchronized void slots(String[] values,boolean supported){slots++;}
    synchronized void present(int[] owned,int gba,int draw,String audio){if(frames==0)firstFrameSample=owned[10];frames++;notifyAll();}
    synchronized void failed(String error){failure=error;notifyAll();}
    synchronized void message(String text){message=text;notifyAll();}
    synchronized void playbackReport(String text){message(text);}
    synchronized void restored(int[] owned,String text){message=text;notifyAll();}
    synchronized void closeFailed(String error){failure=error;notifyAll();}
    synchronized void closed(){closed=true;notifyAll();}
}
