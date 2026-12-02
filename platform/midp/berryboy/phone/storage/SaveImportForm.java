package berryboy.phone.storage;

import berryboy.phone.library.FilePicker;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;

/** Selects a raw battery file and confirms the destination game. */
public final class SaveImportForm implements FilePicker.Selection, CommandListener {
    public interface Selection {
        void replace(String url);
        void back();
        void failed(String error);
    }

    private final Display display;
    private final String game;
    private final Selection selection;
    private final Command replace = new Command("Replace save", Command.OK, 1);
    private final Command back = new Command("Back", Command.BACK, 2);
    private Form confirmation;
    private String sourceUrl;

    public SaveImportForm(Display display, String directory, String game, Selection selection) {
        this.display = display;
        this.game = game;
        this.selection = selection;
        new FilePicker(display, this, false, ".sav", directory, "Choose battery save");
    }

    public synchronized void selected(String url) {
        sourceUrl = url;
        confirmation = new Form("Import battery save");
        confirmation.append("Replace the in-game save for " + game + " and restart it?");
        confirmation.append(url);
        confirmation.append("Choose a save from this game. Raw .sav files carry no game ID.");
        confirmation.addCommand(replace);
        confirmation.addCommand(back);
        confirmation.setCommandListener(this);
        display.setCurrent(confirmation);
    }

    public synchronized void commandAction(Command command, Displayable source) {
        if (confirmation == null || source != confirmation || display.getCurrent() != confirmation) return;
        confirmation = null;
        if (command == replace) selection.replace(sourceUrl);
        else if (command == back) selection.back();
    }

    public void cancelled() { selection.back(); }
    public void failed(String error) { selection.failed(error); }
}
