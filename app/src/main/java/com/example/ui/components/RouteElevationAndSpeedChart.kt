package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.LocationPointEntity

@Composable
fun RouteElevationAndSpeedChart(
    modifier: Modifier = Modifier,
    points: List<LocationPointEntity> = emptyList()
) {
    if (points.size < 2) return

    val maxSpeed = points.maxOfOrNull { it.speed * 3.6f }?.coerceAtLeast(10f) ?: 10f

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "Wykres Prędkości (km/h)",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color(0xFF38BDF8)
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .padding(top = 12.dp)
            ) {
                val width = size.width
                val height = size.height
                val path = Path()

                points.forEachIndexed { index, pt ->
                    val x = (index.toFloat() / (points.size - 1)) * width
                    val speedKmh = pt.speed * 3.6f
                    val y = height - ((speedKmh / maxSpeed) * height)

                    if (index == 0) {
                        path.moveTo(x, y)
                    } else {
                        path.lineTo(x, y)
                    }
                }

                drawPath(
                    path = path,
                    color = Color(0xFF38BDF8),
                    style = Stroke(width = 4f)
                )
            }
        }
    }
}
