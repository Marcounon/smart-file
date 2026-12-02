package com.fuelwise.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The privacy explanation Health Connect links to from its permission screens. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FuelWiseTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("How FuelWise uses your health data", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "FuelWise reads activity, sleep, training and heart data that Garmin Connect shares " +
                                "with Health Connect, and body-composition data that Hume Health shares, to set your " +
                                "daily calorie and macro targets, suggest meals and track progress toward your goals.",
                        )
                        Text(
                            "The data is read-only, is stored only on this phone, and is never uploaded, shared or " +
                                "sold. FuelWise has no account, no server and no internet permission.",
                        )
                        Text("You can withdraw access at any time in Health Connect > App permissions > FuelWise.")
                    }
                }
            }
        }
    }
}
