package app.zuri.android.feature.town

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BusinessTownTest {
    @Test fun `money is short enough for a sign`() {
        assertThat(BusinessTown.money(0)).isEqualTo("K0")
        assertThat(BusinessTown.money(85_000)).isEqualTo("K850")
        assertThat(BusinessTown.money(840_000)).isEqualTo("K8.4k")
        assertThat(BusinessTown.money(4_200_000)).isEqualTo("K42k")
        assertThat(BusinessTown.money(120_000_000)).isEqualTo("K1.2m")
    }
}
