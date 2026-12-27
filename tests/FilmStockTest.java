import com.chroma98.camera.model.CameraState;
import com.chroma98.camera.model.FilmStock;

import java.util.HashSet;
import java.util.Set;

/**
 * Verifies integrity and color-science bounds of all Chroma98 film & CCD profiles.
 */
public final class FilmStockTest {
    public static void main(String[] args) {
        Set<String> ids = new HashSet<>();
        int filmCount = 0;
        int ccdCount = 0;
        int bwCount = 0;

        for (FilmStock s : FilmStock.ALL) {
            if (!ids.add(s.id)) throw new AssertionError("Duplicate stock id: " + s.id);
            assertFinite(s.id, s.exposureBias, -1f, 1f);
            assertFinite(s.id, s.temperature, -1f, 1f);
            assertFinite(s.id, s.tint, -1f, 1f);
            assertFinite(s.id, s.contrast, 0.5f, 1.8f);
            assertFinite(s.id, s.fade, 0f, 0.2f);
            assertFinite(s.id, s.shoulder, 0f, 1f);
            assertFinite(s.id, s.saturation, 0f, 1.8f);
            assertFinite(s.id, s.grainAmount, 0f, 0.2f);
            assertFinite(s.id, s.grainSize, 0.5f, 2.5f);
            assertFinite(s.id, s.halationAmount, 0f, 1f);
            assertFinite(s.id, s.vignetteAmount, 0f, 1f);

            if (s.colorMatrix.length != 9) throw new AssertionError(s.id + " colorMatrix must be 3x3");
            if (s.shadowTint.length != 3 || s.highlightTint.length != 3) {
                throw new AssertionError(s.id + " tint vectors must have length 3");
            }
            if (s.bwWeights.length != 3) throw new AssertionError(s.id + " bwWeights must have length 3");
            float bwSum = s.bwWeights[0] + s.bwWeights[1] + s.bwWeights[2];
            if (Math.abs(bwSum - 1f) > 0.02f) {
                throw new AssertionError(s.id + " bwWeights should sum ~1.0, got " + bwSum);
            }

            if (s.family == FilmStock.Family.FILM_90S) filmCount++;
            else if (s.family == FilmStock.Family.CCD_2000S) ccdCount++;
            else if (s.family == FilmStock.Family.MONOCHROME) bwCount++;
        }

        // Verify byId fallback and lookup
        if (!"cine800t".equals(FilmStock.byId("cine800t").id)) {
            throw new AssertionError("byId lookup failed");
        }
        if (FilmStock.byId("unknown") != FilmStock.ALL[0]) {
            throw new AssertionError("byId fallback failed");
        }

        // Verify AspectRatio math
        if (Math.abs(CameraState.AspectRatio.RATIO_3_2.targetAspectForOrientation(90) - 1.5f) > 0.001f) {
            throw new AssertionError("Landscape 3:2 aspect mismatch");
        }
        if (Math.abs(CameraState.AspectRatio.RATIO_1_1.targetAspectForOrientation(90) - 1.0f) > 0.001f) {
            throw new AssertionError("Square 1:1 aspect mismatch");
        }

        System.out.println("PASS: Verified " + FilmStock.ALL.length + " stocks ("
                + filmCount + " Film, " + ccdCount + " CCD, " + bwCount + " B&W)");
    }

    private static void assertFinite(String id, float val, float min, float max) {
        if (Float.isNaN(val) || Float.isInfinite(val) || val < min || val > max) {
            throw new AssertionError(id + " value out of range [" + min + "," + max + "]: " + val);
        }
    }
}
