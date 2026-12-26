import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/device_blocker_cards.dart';
void main() { testWidgets('preview', (tester) async {
 await tester.binding.setSurfaceSize(const Size(390, 1000));
 await tester.pumpWidget(MaterialApp(theme: ThemeData.dark(useMaterial3: true), home: Scaffold(
 body: RepaintBoundary(key: const ValueKey('preview'), child: Padding(padding: const EdgeInsets.all(18),
 child: DeviceBlockerCards(health: const {'network':'OFFLINE','batteryPaused':true,'batteryPercent':9}, onRetry: () {}))))));
 await expectLater(find.byKey(const ValueKey('preview')), matchesGoldenFile('previews/device-blockers.png'));
}); }
