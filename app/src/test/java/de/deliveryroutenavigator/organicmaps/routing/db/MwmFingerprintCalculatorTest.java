package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class MwmFingerprintCalculatorTest {

    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void missingOrEmptyDirectory_returnsDeterministicEmptyFingerprint() throws IOException {
        final String missing = MwmFingerprintCalculator.compute(new File(temporaryFolder.getRoot(), "does_not_exist"));
        final String empty = MwmFingerprintCalculator.compute(temporaryFolder.newFolder("empty"));
        assertEquals(missing, empty);
    }

    @Test
    public void ignoresNonMwmFiles() throws IOException {
        final File dir = temporaryFolder.newFolder("maps");
        final String initial = MwmFingerprintCalculator.compute(dir);
        writeFile(new File(dir, "countries.json"), "{\"v\":1}", 10_000L);
        assertEquals(initial, MwmFingerprintCalculator.compute(dir));
    }

    @Test
    public void changesWhenMwmAddedModifiedMovedOrDeleted() throws IOException {
        final File dir = temporaryFolder.newFolder("maps_changes");
        final File v1Dir = new File(dir, "260101");
        final File mwm = new File(v1Dir, "Germany_Baden-Wurttemberg.mwm");
        writeFile(mwm, "v1-data", 100_000L);
        final String fp1 = MwmFingerprintCalculator.compute(dir);

        // Same content & timestamp -> identical fingerprint
        assertEquals(fp1, MwmFingerprintCalculator.compute(dir));

        // Update timestamp
        assertEquals(true, mwm.setLastModified(200_000L));
        final String fp2 = MwmFingerprintCalculator.compute(dir);
        assertNotEquals(fp1, fp2);

        // Update size
        writeFile(mwm, "v1-data-longer", 200_000L);
        final String fp3 = MwmFingerprintCalculator.compute(dir);
        assertNotEquals(fp2, fp3);

        // Add another region in a new version subdirectory
        final File v2Dir = new File(dir, "260201");
        final File otherMwm = new File(v2Dir, "Germany_Bavaria.mwm");
        writeFile(otherMwm, "bavaria", 300_000L);
        final String fp4 = MwmFingerprintCalculator.compute(dir);
        assertNotEquals(fp3, fp4);

        // Delete second region -> returns to fp3
        assertEquals(true, otherMwm.delete());
        assertEquals(fp3, MwmFingerprintCalculator.compute(dir));
    }

    private static void writeFile(final File file, final String content, final long lastModified) throws IOException {
        final File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            assertEquals(true, parent.mkdirs());
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(true, file.setLastModified(lastModified));
    }
}
