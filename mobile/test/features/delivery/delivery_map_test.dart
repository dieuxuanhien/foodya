import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:foodya_mobile/features/delivery/presentation/widgets/delivery_map.dart';

void main() {
  test('map rejects missing and malformed coordinates', () {
    expect(const DeliveryMapPoint(0, 0).isValid, isFalse);
    expect(const DeliveryMapPoint(91, 106).isValid, isFalse);
    expect(const DeliveryMapPoint(10, 181).isValid, isFalse);
    expect(DeliveryMapPoint(double.nan, 106).isValid, isFalse);
    expect(const DeliveryMapPoint(10.7769, 106.7009).isValid, isTrue);
    expect(const DeliveryMapPoint(0, 106).isValid, isTrue);
  });

  testWidgets(
    'missing map key keeps the page usable without native map initialization',
    (tester) async {
      await tester.pumpWidget(
        const MaterialApp(home: Scaffold(body: DeliveryMap())),
      );
      expect(find.text('Map is currently unavailable.'), findsOneWidget);
      await tester.pump(const Duration(seconds: 30));
      expect(find.text('Retry map'), findsNothing);
      expect(tester.takeException(), isNull);
    },
  );
}
