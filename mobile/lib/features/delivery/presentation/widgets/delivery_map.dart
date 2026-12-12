import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:maplibre_gl/maplibre_gl.dart';

import '../../../../core/config/goong_map_config.dart';

class DeliveryMapPoint {
  const DeliveryMapPoint(this.latitude, this.longitude, {this.pickup = false});
  final double latitude;
  final double longitude;
  final bool pickup;

  bool get isValid =>
      latitude.isFinite &&
      longitude.isFinite &&
      latitude.abs() <= 90 &&
      longitude.abs() <= 180 &&
      !(latitude == 0 && longitude == 0);
}

/// Goong basemap with known stops. No inferred route is drawn between stops.
class DeliveryMap extends StatefulWidget {
  const DeliveryMap({super.key, this.points = const []});
  final List<DeliveryMapPoint> points;

  @override
  State<DeliveryMap> createState() => _DeliveryMapState();
}

class _DeliveryMapState extends State<DeliveryMap> {
  MapLibreMapController? _controller;
  Timer? _timeout;
  bool _ready = false;
  bool _failed = false;
  int _revision = 0;

  List<DeliveryMapPoint> get _points =>
      widget.points.where((p) => p.isValid).toList();
  bool get _supported =>
      !kIsWeb &&
      (defaultTargetPlatform == TargetPlatform.android ||
          defaultTargetPlatform == TargetPlatform.iOS);

  @override
  void initState() {
    super.initState();
    _startTimeout();
  }

  void _startTimeout() {
    _timeout?.cancel();
    if (GoongMapConfig.tilesKey.trim().isEmpty || !_supported) return;
    _timeout = Timer(const Duration(seconds: 25), () {
      if (mounted && !_ready) setState(() => _failed = true);
    });
  }

  @override
  void didUpdateWidget(covariant DeliveryMap oldWidget) {
    super.didUpdateWidget(oldWidget);
    String signature(List<DeliveryMapPoint> points) =>
        points.map((p) => '${p.latitude},${p.longitude},${p.pickup}').join(';');
    if (signature(oldWidget.points) != signature(widget.points)) {
      _revision++;
      _controller = null;
      _ready = false;
      _failed = false;
      _startTimeout();
    }
  }

  Future<void> _onStyleLoaded() async {
    final controller = _controller;
    if (controller == null || !mounted || _failed) return;
    final revision = _revision;
    try {
      final points = _points;
      for (final point in points) {
        if (!mounted || revision != _revision) return;
        await controller.addCircle(
          CircleOptions(
            geometry: LatLng(point.latitude, point.longitude),
            circleRadius: 8,
            circleColor: point.pickup ? '#EA580C' : '#16A34A',
            circleStrokeColor: '#FFFFFF',
            circleStrokeWidth: 2,
          ),
        );
      }
      if (!mounted || revision != _revision) return;
      if (points.length > 1) {
        final latitudes = points.map((p) => p.latitude);
        final longitudes = points.map((p) => p.longitude);
        await controller.moveCamera(
          CameraUpdate.newLatLngBounds(
            LatLngBounds(
              southwest: LatLng(
                latitudes.reduce(math.min) - .001,
                longitudes.reduce(math.min) - .001,
              ),
              northeast: LatLng(
                latitudes.reduce(math.max) + .001,
                longitudes.reduce(math.max) + .001,
              ),
            ),
            left: 36,
            top: 36,
            right: 36,
            bottom: 36,
          ),
        );
      }
      if (mounted && revision == _revision) {
        _timeout?.cancel();
        setState(() => _ready = true);
      }
    } catch (_) {
      if (mounted && revision == _revision) {
        _timeout?.cancel();
        setState(() => _failed = true);
      }
    }
  }

  @override
  void dispose() {
    _timeout?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final points = _points;
    final configured = GoongMapConfig.tilesKey.trim().isNotEmpty;
    if (!configured || !_supported || _failed) {
      return Card(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            children: [
              const Icon(Icons.map_outlined),
              const SizedBox(height: 8),
              Text(
                _failed
                    ? 'Map could not load. Check your connection and try again.'
                    : !_supported
                    ? 'Maps are available in the Android and iOS app.'
                    : 'Map is currently unavailable.',
              ),
              if (_failed)
                TextButton(
                  onPressed: () {
                    setState(() {
                      _revision++;
                      _controller = null;
                      _failed = false;
                      _ready = false;
                    });
                    _startTimeout();
                  },
                  child: const Text('Retry map'),
                ),
            ],
          ),
        ),
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        ClipRRect(
          borderRadius: BorderRadius.circular(12),
          child: SizedBox(
            height: 280,
            child: Stack(
              children: [
                MapLibreMap(
                  key: ValueKey(_revision),
                  styleString: GoongMapConfig.styleUrl,
                  initialCameraPosition: CameraPosition(
                    target:
                        points.isEmpty
                            ? const LatLng(10.7769, 106.7009)
                            : LatLng(
                              points.first.latitude,
                              points.first.longitude,
                            ),
                    zoom: points.isEmpty ? 10 : 14,
                  ),
                  onMapCreated: (controller) => _controller = controller,
                  onStyleLoadedCallback: _onStyleLoaded,
                ),
                if (!_ready)
                  const Positioned(
                    top: 0,
                    left: 0,
                    right: 0,
                    child: LinearProgressIndicator(),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 8),
        Text(
          points.isEmpty
              ? 'Overview map · stop locations are unavailable.'
              : 'Orange: pickup · Green: delivery',
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ],
    );
  }
}
