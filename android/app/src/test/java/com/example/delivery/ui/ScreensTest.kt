package com.example.delivery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.delivery.data.JobEntity
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// The driver app's screens from sample data. Assertions run on every test run; PNGs are written with -Precord.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val jobs = listOf(
        JobEntity("job-1001", "Northern Quarter Cafe", "14 Oldham St, Manchester M1 1JQ", 53.483, -2.236, "12:00", "picked_up", 3, "delivered"),
        JobEntity("job-1002", "Ancoats Bikes", "9 Blossom St, Manchester M4 6AJ", 53.485, -2.226, "14:00", "picked_up", 2, null),
        JobEntity("job-1003", "Castlefield Studio", "2 Liverpool Rd, Manchester M3 4JR", 53.476, -2.254, "16:00", "assigned", 1, null),
    )

    private fun shot(name: String) = compose.onRoot().captureRoboImage("../../docs/screenshots/android-$name.png")

    @Test fun signIn() {
        compose.setContent { MaterialTheme { LoginScreen { _, _, _ -> } } }
        compose.onNodeWithText("Start shift").assertIsEnabled()
        shot("01-sign-in")
    }

    @Test fun jobsWhileOffline() {
        compose.setContent {
            MaterialTheme {
                JobsContent(jobs, toSend = 1, pings = 42, rejected = emptyList(), onShift = {}, onOpen = {}) {
                    // Google Maps needs Play services and a key; the slot keeps the layout honest.
                    Box(Modifier.fillMaxWidth().height(220.dp).background(Color(0xFFE3EAE6)), contentAlignment = Alignment.Center) { Text("Map: 3 jobs") }
                }
            }
        }
        compose.onNodeWithText("Delivered (sending)").assertExists()
        compose.onNodeWithText("Picked up").assertExists()          // a status label, not the raw "picked_up" code
        compose.onNodeWithText("1 to send").assertExists()
        shot("02-jobs-offline")
    }

    @Test fun deliveredNeedsAPhoto() {
        compose.setContent { MaterialTheme { JobContent(jobs[1], hasPhoto = false, {}, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("Delivered").assertIsNotEnabled()
        shot("03-job-photo-required")
    }

    @Test fun deliveredWithPhoto() {
        compose.setContent { MaterialTheme { JobContent(jobs[1], hasPhoto = true, {}, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("Delivered").assertIsEnabled()
        shot("04-job-ready")
    }

    @Test fun assignedJobStartsWithPickUp() {
        compose.setContent { MaterialTheme { JobContent(jobs[2], hasPhoto = false, {}, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("Picked up").assertIsEnabled()
        shot("05-job-assigned")
    }
}
