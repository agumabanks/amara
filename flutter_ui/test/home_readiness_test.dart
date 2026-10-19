import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/home/home_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  for (final scale in [1.0, 2.0]) {
    testWidgets('Home handles text scale $scale', (tester) async {
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(
            const MethodChannel('com.sanaa.agent/core'),
            (call) async {
              switch (call.method) {
                case 'autonomousDashboard':
                  return {
                    'loop': {'running': true, 'ownerOn': true},
                    'queue': {'dueCount': 2, 'scheduledCount': 3},
                  };
                case 'capabilityHealth':
                  return {'accessibilityBound': true};
                case 'revenueDashboard':
                  return {
                    'qualifiedInquiriesToday': 4,
                    'weeklyVerifiedSales': 3,
                    'commercialSetupMissing': ['APPROVED_PRODUCTS'],
                    'reportingZone': 'Africa/Kampala',
                  };
                default:
                  return <String, dynamic>{};
              }
            },
          );
      tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
      await tester.pumpWidget(
        MaterialApp(
          theme: ThemeData.dark(useMaterial3: true),
          home: MediaQuery(
            data: MediaQueryData(
              size: const Size(390, 844),
              textScaler: TextScaler.linear(scale),
              disableAnimations: true,
            ),
            child: const HomeScreen(),
          ),
        ),
      );
      await tester.pump(const Duration(milliseconds: 100));
      expect(find.text('Talk to Amara'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Your business today'),
        250,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('Your business today'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Sales · last 7 days'),
        150,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('4'), findsWidgets);
      expect(find.text('3'), findsWidgets);
      expect(find.text('Sales · last 7 days'), findsOneWidget);
      expect(find.textContaining('Sales setup needs attention:'), findsOneWidget);
      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox());
    });
  }
}
