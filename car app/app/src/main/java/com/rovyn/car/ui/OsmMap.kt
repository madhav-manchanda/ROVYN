package com.rovyn.car.ui

import android.graphics.Color as AndroidColor
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OsmMap(
    modifier: Modifier = Modifier,
    latitude: Double?,
    longitude: Double?,
    emptyMessage: String = "Waiting for a vehicle location",
    routePoints: List<Pair<Double, Double>> = emptyList(),
    playbackIndex: Int = routePoints.lastIndex
) {
    val route = routePoints.filter { it.first.isFinite() && it.first in -90.0..90.0 && it.second.isFinite() && it.second in -180.0..180.0 }
    val routeMode = route.size > 1
    val routeIndex = playbackIndex.coerceIn(0, (route.size - 1).coerceAtLeast(0))
    val displayLatitude = if (routeMode) route[routeIndex].first else latitude
    val displayLongitude = if (routeMode) route[routeIndex].second else longitude
    val mapKey = if (routeMode) "route:${route.hashCode()}" else "point:$latitude:$longitude"
    val validFix = latitude?.isFinite() == true && longitude?.isFinite() == true &&
        latitude in -85.0..85.0 && longitude in -180.0..180.0
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.clip(shape).background(Color(0xFFE7E8E2))) {
        if (validFix || routeMode) {
            val points = if (routeMode) route else listOf(displayLatitude!! to displayLongitude!!)
            val html = leafletMapHtml(points, routeIndex, routeMode)
            var mapUnavailable by remember(mapKey) { mutableStateOf(false) }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(AndroidColor.rgb(231, 232, 226))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.userAgentString = "${settings.userAgentString} ROVYN-Car/1.0 (Android)"
                        webViewClient = object : WebViewClient() {
                            override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                                if (request.isForMainFrame) mapUnavailable = true
                            }

                            override fun onPageFinished(view: WebView, pageUrl: String?) {
                                mapUnavailable = false
                                view.evaluateJavascript("window.rovynRender && window.rovynRender()", null)
                            }
                        }
                        tag = mapKey
                        loadDataWithBaseURL("https://www.openstreetmap.org/", html, "text/html", "UTF-8", null)
                    }
                },
                update = { view ->
                    if (view.tag != mapKey) {
                        view.tag = mapKey
                        view.loadDataWithBaseURL("https://www.openstreetmap.org/", html, "text/html", "UTF-8", null)
                    } else if (routeMode) view.evaluateJavascript("window.rovynMove && window.rovynMove($routeIndex)", null)
                },
                onRelease = { it.stopLoading(); it.destroy() }
            )
            if (validFix || routeMode) {
                Box(
                    Modifier.align(Alignment.Center).size(24.dp)
                        .background(Color(0xFFB07A3D), CircleShape)
                        .border(3.dp, Color.White, CircleShape)
                )
            }
            Text(
                "© OpenStreetMap contributors · map area loads online",
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(Color.White.copy(alpha = 0.88f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color(0xFF333333),
                fontSize = 10.sp
            )
            if (mapUnavailable) {
                Text("Map unavailable · check internet", modifier = Modifier.align(Alignment.Center)
                    .background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(8.dp)).padding(12.dp), color = Color(0xFF333333))
            }
        } else {
            Text(emptyMessage, modifier = Modifier.align(Alignment.Center).padding(20.dp), color = Color(0xFF55584F))
        }
    }
}

private fun leafletMapHtml(points: List<Pair<Double, Double>>, index: Int, showRoute: Boolean): String {
    val coordinates = points.joinToString(",") { "[${it.first},${it.second}]" }
    return """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"><style>html,body,#map{height:100%;width:100%;margin:0;background:#e7e8e2;overflow:hidden}#tiles img{position:absolute;width:256px;height:256px}#route{position:absolute;inset:0;width:100%;height:100%;pointer-events:none}.marker{display:none;position:absolute;width:18px;height:18px;border:3px solid white;border-radius:50%;background:#b07a3d;box-shadow:0 1px 5px #333;transform:translate(-50%,-50%)}.controls{position:absolute;z-index:3;right:10px;top:10px;display:grid;gap:5px}.controls button{width:36px;height:36px;border:0;border-radius:18px;background:#fff;color:#222;font-size:22px;box-shadow:0 1px 4px #666}.error{position:absolute;z-index:4;left:12px;right:12px;top:40%;padding:12px;background:#fffc;border-radius:10px;font:14px sans-serif;color:#333;text-align:center}</style></head><body><div id="map"><div id="tiles"></div><svg id="route"></svg><div id="marker" class="marker"></div><div class="controls"><button onclick="zoom(1)">+</button><button onclick="zoom(-1)">−</button></div></div><script>const pts=[$coordinates],idx=$index,routeMode=${showRoute};let markerIndex=idx,center=pts[idx],z=${if (showRoute) 14 else 15};const tiles=document.getElementById('tiles'),marker=document.getElementById('marker'),svg=document.getElementById('route'),map=document.getElementById('map');function world(p,z){const n=2**z,lat=Math.max(-85.0511,Math.min(85.0511,p[0]))*Math.PI/180;return [(p[1]+180)/360*n,(1-Math.asinh(Math.tan(lat))/Math.PI)/2*n]}function render(){const w=map.clientWidth||window.innerWidth,h=map.clientHeight||window.innerHeight,c=world(center,z),px=c[0]*256,py=c[1]*256,left=px-w/2,top=py-h/2,tx=Math.floor(left/256),ty=Math.floor(top/256),nx=Math.ceil(w/256)+2,ny=Math.ceil(h/256)+2;tiles.innerHTML='';let failed=0;for(let y=0;y<ny;y++)for(let x=0;x<nx;x++){const ix=tx+x,iy=ty+y;if(iy<0||iy>=2**z)continue;const im=document.createElement('img');im.src='https://tile.openstreetmap.org/'+z+'/'+((ix%(2**z)+2**z)%(2**z))+'/'+iy+'.png';im.style.left=(ix*256-left)+'px';im.style.top=(iy*256-top)+'px';im.onerror=()=>{if(++failed>=3&&!document.querySelector('.error'))map.insertAdjacentHTML('beforeend','<div class=error>Map tiles are unavailable. Check internet and try again.</div>')};im.onload=()=>{if(failed===0)document.querySelector('.error')?.remove()};tiles.appendChild(im)}function pos(p){const q=world(p,z);return [q[0]*256-left,q[1]*256-top]}const m=pos(pts[markerIndex]);marker.style.left=m[0]+'px';marker.style.top=m[1]+'px';svg.innerHTML='';if(routeMode){const line=document.createElementNS('http://www.w3.org/2000/svg','polyline');line.setAttribute('points',pts.map(p=>pos(p).join(',')).join(' '));line.setAttribute('fill','none');line.setAttribute('stroke','#54724c');line.setAttribute('stroke-width','5');line.setAttribute('stroke-linecap','round');line.setAttribute('stroke-linejoin','round');svg.appendChild(line)}}function zoom(d){z=Math.max(3,Math.min(19,z+d));render()}window.rovynMove=n=>{if(n>=0&&n<pts.length){markerIndex=n;center=pts[n];render()}};window.rovynRender=render;window.addEventListener('resize',render);if(window.ResizeObserver)new ResizeObserver(()=>render()).observe(map);window.addEventListener('load',()=>requestAnimationFrame(()=>requestAnimationFrame(render)));requestAnimationFrame(()=>requestAnimationFrame(render));</script></body></html>"""
}




