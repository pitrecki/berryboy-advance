package berryboy.build.phone;

import static org.assertj.core.api.Assertions.assertThat;

import berryboy.DemoRom;
import berryboy.MachineState;
import berryboy.build.PhoneHarness;
import berryboy.cartridge.Cartridge;
import berryboy.cartridge.CartridgeBackup;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("build")
class PhoneSaveImportTest {
    @TempDir Path temporary;

    @Test
    void replacesTheCurrentBatterySaveOnlyAfterConfirmationAndACompleteCommit() throws Exception {
        var rom = DemoRom.create();
        var cartridge = new Cartridge(rom);
        var bios = new byte[16384];
        bios[1] = (byte) 0xf0;
        bios[2] = (byte) 0x9f;
        bios[3] = (byte) 0xe5; // LDR PC, [PC].
        bios[11] = 8; // Jump to the cartridge at 0x08000000.
        var game = Files.write(temporary.resolve("game.gba"), rom);
        var biosFile = Files.write(temporary.resolve("bios.bin"), bios);
        var original = new CartridgeBackup(CartridgeBackup.SRAM).snapshot();
        var legacy = Files.write(temporary.resolve("game.sav"), original);
        var baseline = original.clone();
        baseline[27] = 42;
        var replacement = original.clone();
        replacement[27] = 58;
        Files.write(temporary.resolve("baseline.sav"), baseline);
        var transfers = Files.createDirectory(temporary.resolve("Transferred saves"));
        var source = Files.write(transfers.resolve("replacement.SAV"), replacement);
        Files.write(transfers.resolve("short.sav"), new byte[]{58});
        var classes = temporary.resolve("classes");
        var root = Path.of(System.getProperty("berryboy.projectRoot", ".")).toAbsolutePath();
        assertThat(PhoneHarness.compileUi(root, classes)).isZero();

        try (var h = new PhoneUiDriver(classes, game, cartridge.checksum())) {
            h.select("Open game");
            h.text(0, game.toUri().toASCIIString());
            h.text(1, biosFile.toUri().toASCIIString());
            h.command("Start game");
            h.frames(3);
            h.pause();
            pick(h, "baseline.sav", false);
            h.command("Replace save");
            imported(h);
            h.select("Resume game");
            h.frames(3);
            h.pause();
            var before = h.save(0);
            assertThat(h.backup()).isEqualTo(baseline);

            pick(h, "replacement.SAV", true);
            assertThat(h.formText(0)).contains(cartridge.title());
            assertThat(h.formText(1)).endsWith("/replacement.SAV");
            h.command("Back");
            assertPreserved(h, before, baseline);

            pick(h, "short.sav", true);
            h.command("Replace save");
            h.messageContaining("Battery save must be 32768 bytes");
            assertPreserved(h, before, baseline);

            pick(h, "replacement.SAV", true);
            h.failWriteAfter(13);
            h.command("Replace save");
            h.messageContaining("Injected partial write");
            assertPreserved(h, before, baseline);

            pick(h, "replacement.SAV", true);
            h.failRecordCommit();
            h.command("Replace save");
            h.messageContaining("Injected record commit failure");
            assertPreserved(h, before, baseline);

            pick(h, "replacement.SAV", true);
            h.command("Replace save");
            imported(h);
            assertThat(h.backup()).isEqualTo(replacement);
            assertThat(h.slot(0)).isEqualTo(before);
            var fresh = MachineState.load(rom, bios, h.save(1));
            assertThat(fresh.clock.now()).isZero();
            assertThat(fresh.memory.backup().snapshot()).isEqualTo(replacement);

            h.reopen();
            h.select("Open game");
            h.command("Start game");
            h.frames(3);
            h.pause();
            var reopened = MachineState.load(rom, bios, h.save(2));
            assertThat(reopened.memory.backup().snapshot()).isEqualTo(replacement);
            assertThat(Files.readAllBytes(legacy)).isEqualTo(original);
            assertThat(Files.readAllBytes(source)).isEqualTo(replacement);
        }
    }

    private static void pick(PhoneUiDriver h, String name, boolean nested) throws Exception {
        h.select("Import battery save");
        h.awaitTitle("Choose battery save");
        if (nested) {
            h.choose("Transferred saves/");
            h.awaitTitle("Choose battery save");
        }
        h.choose(name);
        h.awaitTitle("Import battery save");
    }

    private static void imported(PhoneUiDriver h) throws Exception {
        h.message("Battery save imported. Resume to boot.");
        h.idle();
    }

    private static void assertPreserved(PhoneUiDriver h, byte[] state, byte[] battery) throws Exception {
        h.idle();
        assertThat(h.backup()).isEqualTo(battery);
        assertThat(h.save(0)).isEqualTo(state);
    }
}
