package io.github.sumirenokai.vesqen.ui.screens;

import io.github.sumirenokai.vesqen.premium.LicenseState;
import io.github.sumirenokai.vesqen.premium.PremiumState;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LicenseEntryPolicyTest {
    @Test public void anActiveInstallationCanEnterAReplacementCode() {
        assertTrue("The activation form must remain available with an active license",
            LicenseEntryPolicyKt.canEnterLicenseCode(new LicenseState.Active("MPD7-YR0C-NMCS-WWM4", 4)));
    }

    /** Only someone who has bought can have a license that cannot be read (#505). */
    @Test public void anUnreadableLicenseHidesTheTrialAndTakesNoCode() {
        assertFalse(LicenseEntryPolicyKt.canEnterLicenseCode(LicenseState.Unavailable.INSTANCE));
        assertTrue(PremiumScreenKt.awaits(PremiumState.TrialEnded.INSTANCE, LicenseState.Unavailable.INSTANCE));
        assertFalse(PremiumScreenKt.awaits(PremiumState.TrialEnded.INSTANCE, LicenseState.None.INSTANCE));
        assertFalse(PremiumScreenKt.awaits(PremiumState.Unlocked.INSTANCE, LicenseState.Unavailable.INSTANCE));
    }
}
