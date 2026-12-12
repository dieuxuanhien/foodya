class GoongMapConfig {
  static const tilesKey = String.fromEnvironment('FOODYA_GOONG_MAPTILES_KEY');

  static String get styleUrl =>
      Uri.https('tiles.goong.io', '/assets/goong_map_web.json', {
        'api_key': tilesKey.trim(),
      }).toString();
}
