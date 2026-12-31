package tricorder

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Pressure
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.time.Instant

@androidx.annotation.RequiresApi(26)
class FillActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        lifecycleScope.launch {
            val now = Instant.now(); val by = Metadata.manualEntry()
            fun ago(m: Long) = now.minusSeconds(m * 60)
            runCatching {
                HealthConnectClient.getOrCreate(this@FillActivity).insertRecords(listOf(
                    HeartRateRecord(ago(600), null, ago(5), null, (0..119).map { HeartRateRecord.Sample(ago(600 - it * 5L), 61L + it % 17 + it / 10) }, by),
                    OxygenSaturationRecord(ago(180), null, Percentage(97.0), by), BloodPressureRecord(ago(3000), null, by, Pressure.millimetersOfMercury(121.0), Pressure.millimetersOfMercury(78.0)), StepsRecord(ago(3), null, ago(1), null, 4321, by)))
            }.fold({ Log.i("tricorder", "filled") }, { Log.e("tricorder", "not filled", it) }); finish()
        }
    }
}
