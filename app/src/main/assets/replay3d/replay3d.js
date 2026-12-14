// The replay's 3D view: MapLibre GL JS with real terrain (AWS terrain tiles) under Esri satellite pictures. The app drives it:
// it sends the position, camera and path, this page only draws. Messages back go to the app through the "Android" object.
(function () {
  var map = null;
  var userMoving = false;
  var marker = null;
  var emptyLines = { type: 'FeatureCollection', features: [] };

  function lines(coords) {
    return { type: 'FeatureCollection', features: [{ type: 'Feature', properties: {}, geometry: { type: 'MultiLineString', coordinates: coords } }] };
  }

  function start() {
    map = new maplibregl.Map({
      container: 'map',
      style: {
        version: 8,
        sources: {
          sat: {
            type: 'raster', tileSize: 256, maxzoom: 19,
            tiles: ['https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}'],
            attribution: 'Imagery &copy; Esri, Maxar, Earthstar Geographics'
          },
          names: {
            type: 'raster', tileSize: 256, maxzoom: 19,
            tiles: ['https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile/{z}/{y}/{x}'],
            attribution: 'Names &copy; Esri'
          }
        },
        layers: [
          { id: 'bg', type: 'background', paint: { 'background-color': '#101010' } },
          { id: 'sat', type: 'raster', source: 'sat' },
          { id: 'names', type: 'raster', source: 'names', paint: { 'raster-opacity': 0.95 } }
        ]
      },
      center: [0, 0], zoom: 2, pitch: 60, bearing: 0, maxPitch: 85,
      attributionControl: false, fadeDuration: 0
    });
    map.addControl(new maplibregl.AttributionControl({ compact: true, customAttribution: 'Terrain: Mapzen, AWS Open Data' }), 'bottom-right');

    map.on('load', function () {
      map.addSource('dem', {
        type: 'raster-dem', tileSize: 256, maxzoom: 15, encoding: 'terrarium',
        tiles: ['https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png']
      });
      map.setTerrain({ source: 'dem', exaggeration: 1.3 });
      map.addSource('trail', { type: 'geojson', data: emptyLines });
      map.addSource('recent', { type: 'geojson', data: emptyLines });
      map.addSource('dot', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } });
      var line = function (id, source, width, opacity) {
        map.addLayer({
          id: id, type: 'line', source: source,
          layout: { 'line-cap': 'round', 'line-join': 'round' },
          paint: { 'line-color': '#ff6a00', 'line-width': width, 'line-opacity': opacity }
        });
      };
      line('trail', 'trail', 4, 0.6);
      line('recent', 'recent', 6, 1);
      map.addLayer({
        id: 'dot', type: 'circle', source: 'dot',
        paint: { 'circle-radius': 7, 'circle-color': '#ff6a00', 'circle-stroke-color': '#ffffff', 'circle-stroke-width': 2.5 }
      });
      var el = document.createElement('div');
      el.className = 'dot';
      marker = new maplibregl.Marker({ element: el, anchor: 'bottom', offset: [0, -4] }).setLngLat([0, 0]);
      marker.addTo(map);
      marker.getElement().style.display = 'none';
      Android.ready();
    });

    // A finger on the map is the finger's, not ours: while it moves the map, the app's camera moves are ignored, and when it stops the
    // app is told what it left (angle, tilt, zoom, and how far the dot is from the middle of the screen).
    map.on('movestart', function (e) { if (e.originalEvent) userMoving = true; });
    map.on('moveend', function () {
      if (!userMoving) return;
      userMoving = false;
      var dotPx = null;
      var d = map.getSource('dot') && lastDot;
      if (d) { var p = map.project(d); var c = map.getContainer(); dotPx = Math.hypot(p.x - c.clientWidth / 2, p.y - c.clientHeight / 2); }
      Android.user(map.getBearing(), map.getPitch(), map.getZoom(), dotPx === null ? 0 : dotPx);
    });

    var errors = 0;
    var errBy = {};
    var lastErr = '';
    map.on('error', function (e) {
      errors++;
      var src = (e && e.sourceId) || '?';
      errBy[src] = (errBy[src] || 0) + 1;
      lastErr = String((e && e.error && e.error.message) || 'map error').slice(0, 80);
      if (errors <= 3 || errors % 20 === 0) Android.problem(lastErr);
    });
    map.on('idle', function () { Android.idle(); });
    // What the map is doing, once a second, for the app to show (so a blank map can be told apart from a slow one).
    var tiles = {};
    map.on('sourcedata', function (e) { if (e.tile && e.sourceId) tiles[e.sourceId] = (tiles[e.sourceId] || 0) + 1; });
    // A blank-map check: a few seconds after the camera first lands on the dot, read a few pixels back. The background is exactly #101010, so
    // pixels that are all that colour mean nothing but the background was drawn. Then the terrain is switched off (some phones draw
    // nothing with it) and the check is run again.
    var px = '-';
    var checkAt = 0;
    var attempts = 0;
    var wantRead = false;
    window.armCheck = function () { if (!checkAt) checkAt = Date.now() + 4000; };
    map.on('render', function () {
      if (!wantRead) return;
      wantRead = false;
      var gl = map.getCanvas().getContext('webgl2') || map.getCanvas().getContext('webgl');
      if (!gl) { px = 'nogl'; return; }
      var w = gl.drawingBufferWidth, h = gl.drawingBufferHeight, buf = new Uint8Array(4), blank = true, seen = [];
      [[0.3, 0.3], [0.7, 0.3], [0.5, 0.5], [0.3, 0.7], [0.7, 0.7]].forEach(function (q) {
        gl.readPixels(Math.floor(w * q[0]), Math.floor(h * q[1]), 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, buf);
        seen.push(buf[0] + ',' + buf[1] + ',' + buf[2]);
        if (Math.abs(buf[0] - 16) > 3 || Math.abs(buf[1] - 16) > 3 || Math.abs(buf[2] - 16) > 3) blank = false;
      });
      px = (blank ? 'BLANK ' : 'drawn ') + seen[2];
      if (blank && attempts === 0 && map.getTerrain()) {
        map.setTerrain(null);
        px += ' -> terrain off';
        attempts = 1;
        checkAt = Date.now() + 4000;
      }
    });
    setInterval(function () {
      if (checkAt && Date.now() >= checkAt) { checkAt = 0; wantRead = true; map.triggerRepaint(); }
    }, 500);
    setInterval(function () {
      var c = map.getCanvas();
      var gl = c && (c.getContext('webgl2') || c.getContext('webgl'));
      var c0 = map.getCenter();
      var ok = Object.keys(tiles).map(function (k) { return k + ' ' + tiles[k] + (errBy[k] ? '/' + errBy[k] + 'err' : ''); }).join(', ');
      Android.status('canvas ' + (c ? c.width + 'x' + c.height : '-') + ' z' + map.getZoom().toFixed(1) + ' p' + map.getPitch().toFixed(0) +
        ' @' + c0.lat.toFixed(3) + ',' + c0.lng.toFixed(3) + ' | tiles: ' + (ok || 'none') + (lastErr ? ' | ' + lastErr : '') + (gl ? '' : ' | no webgl') +
        ' | px ' + px + ' | terrain ' + (map.getTerrain() ? 'on' : 'off'));
    }, 1000);
  }

  var lastDot = null;

  window.setColor = function (hex) {
    if (!map || !map.getLayer('trail')) return;
    ['trail', 'recent'].forEach(function (id) { map.setPaintProperty(id, 'line-color', hex); });
    map.setPaintProperty('dot', 'circle-color', hex);
  };
  window.setIcon = function (text) { if (marker) marker.getElement().textContent = text; };
  window.trail = function (faint, recent) {
    if (!map || !map.getSource('trail')) return;
    map.getSource('trail').setData(lines(faint));
    map.getSource('recent').setData(lines(recent));
  };
  // One frame: the dot, and (when [jump]) the camera.
  window.f = function (lat, lng, bearing, pitch, zoom, jump) {
    if (!map || !marker) return;
    lastDot = [lng, lat];
    if (window.armCheck) window.armCheck();
    map.getSource('dot').setData({ type: 'Feature', properties: {}, geometry: { type: 'Point', coordinates: [lng, lat] } });
    marker.setLngLat([lng, lat]);
    marker.getElement().style.display = '';
    if (jump && !userMoving) map.jumpTo({ center: [lng, lat], bearing: bearing, pitch: pitch, zoom: zoom });
  };
  window.fit = function (west, south, east, north) {
    if (!map) return;
    userMoving = false;
    map.fitBounds([[west, south], [east, north]], { padding: 40, pitch: 45, bearing: 0, duration: 0, maxZoom: 16 });
    map.once('moveend', function () { Android.fitted(map.getZoom(), map.getPitch()); });
  };

  start();
})();
