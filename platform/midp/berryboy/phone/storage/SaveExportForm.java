package berryboy.phone.storage;

import berryboy.phone.library.FilePicker;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.TextField;

/** Picks a destination. The session owns the cartridge bytes and file write. */
public final class SaveExportForm implements CommandListener, FilePicker.Selection {
    public interface Selection {
        void export(String directory, String fileName);
        void back();
    }

    private final Command export = new Command("Export save", Command.OK, 1);
    private final Command browse = new Command("Browse folders", Command.SCREEN, 2);
    private final Command back = new Command("Back", Command.BACK, 3);
    private final Form form = new Form("Export battery save");
    private final Display display;
    private final Selection selection;
    private final TextField folder;
    private final TextField name = new TextField("File name (.sav)", "battery.sav", 64, TextField.ANY);
    private boolean closed;

    public SaveExportForm(Display display, String directory, String game, Selection selection) {
        this.display = display;
        this.selection = selection;
        folder = new TextField("Destination folder", directory, 512, TextField.ANY);
        form.append(folder);
        form.append(name);
        form.append(game);
        form.addCommand(export);
        form.addCommand(browse);
        form.addCommand(back);
        form.setCommandListener(this);
        display.setCurrent(form);
    }

    public synchronized void commandAction(Command command, Displayable source) {
        if (closed || source != form || display.getCurrent() != form) return;
        if (command == browse) {
            try { new FilePicker(display, this, true, "", folder.getString(), "Choose export folder"); }
            catch (IllegalArgumentException error) { failed(error.getMessage()); }
        } else if (command == export) {
            closed = true;
            selection.export(folder.getString(), name.getString());
        } else if (command == back) {
            closed = true;
            selection.back();
        }
    }

    public synchronized void selected(String url) {
        if (!closed) {
            folder.setString(url);
            form.setTitle("Export battery save");
            display.setCurrent(form);
        }
    }

    public synchronized void cancelled() { if (!closed) display.setCurrent(form); }
    public synchronized void failed(String error) { if (!closed) { form.setTitle(error); display.setCurrent(form); } }
}
