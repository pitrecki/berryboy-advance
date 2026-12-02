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
class PhoneSaveExportTest {
    @TempDir Path temporary;

    @Test
    void exportsThroughThePickerWithoutOverwritingSavesOrPublishingAPartialFile() throws Exception {
        var rom = DemoRom.create();
        var bios = new byte[16384];
        bios[1] = (byte) 0xf0;
        bios[2] = (byte) 0x9f;
        bios[3] = (byte) 0xe5; // LDR PC, [PC].
        bios[11] = 8; // Jump to the cartridge at 0x08000000.
        var game = temporary.resolve("source.gba");
        var biosFile = temporary.resolve("gba-bios.bin");
        var legacy = temporary.resolve("source.sav");
        var target = Files.createDirectory(temporary.resolve("Backup saves"));
        var battery = new CartridgeBackup(CartridgeBackup.SRAM).snapshot();
        battery[27] = 42;
        Files.write(game, rom);
        Files.write(biosFile, bios);
        Files.write(legacy, battery);
        var classes = temporary.resolve("classes");
        var root = Path.of(System.getProperty("berryboy.projectRoot", ".")).toAbsolutePath();
        assertThat(PhoneHarness.compileUi(root, classes)).isZero();

        try (var h = new PhoneUiDriver(classes, game, new Cartridge(rom).checksum())) {
            h.select("Open game");
            h.text(0, game.toUri().toASCIIString());
            h.text(1, biosFile.toUri().toASCIIString());
            h.command("Start game");
            h.frames(3);
            h.pause();
            var before = h.save(0);

            h.select("Export battery save");
            h.command("Browse folders");
            h.awaitTitle("Choose export folder");
            h.choose("Backup saves/");
            h.awaitTitle("Choose export folder");
            h.command("Use this folder");
            h.awaitTitle("Export battery save");
            h.text(1, "battery copy.sav");
            h.command("Export save");
            h.message("Exported battery copy.sav");
            h.idle();
            assertThat(Files.readAllBytes(target.resolve("battery copy.sav"))).isEqualTo(battery);

            submit(h, temporary, "source.sav");
            h.messageContaining("already exists");
            h.idle();
            assertThat(Files.readAllBytes(legacy)).isEqualTo(battery);

            var finalPath = target.resolve("retry.sav");
            var staging = target.resolve("retry.sav.berryboy-tmp");
            Files.write(staging, new byte[]{58});
            submit(h, target, "retry.sav");
            h.messageContaining("retry.sav.berryboy-tmp");
            h.idle();
            assertThat(Files.readAllBytes(staging)).containsExactly((byte) 58);
            assertThat(finalPath).doesNotExist();
            Files.delete(staging);

            h.failWriteAfter(13);
            submit(h, target, "retry.sav");
            h.messageContaining("Injected partial write");
            h.idle();
            assertThat(finalPath).doesNotExist();
            assertThat(staging).doesNotExist();

            submit(h, target, "retry.sav");
            h.message("Exported retry.sav");
            h.idle();
            assertThat(Files.readAllBytes(finalPath)).isEqualTo(battery);
            assertThat(h.save(0)).isEqualTo(before);
            assertThat(MachineState.load(rom, bios, before).memory.backup().snapshot()).isEqualTo(battery);
        }
    }

    private static void submit(PhoneUiDriver h, Path directory, String name) throws Exception {
        h.select("Export battery save");
        h.text(0, directory.toUri().toASCIIString());
        h.text(1, name);
        h.command("Export save");
    }
}
