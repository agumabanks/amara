import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/market/market_screen.dart';
import 'package:sanaa_agent_ui/screens/market/insight_sheet.dart';
import 'package:sanaa_agent_ui/screens/doctor/doctor_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  for (final scale in [1.0, 2.0]) {
    testWidgets(
      'Market explains stale evidence and queues research without changing settings at $scale',
      (tester) async {
        final calls = <String>[];
        tester.view.physicalSize = const Size(390, 844);
        tester.view.devicePixelRatio = 1;
        addTearDown(tester.view.resetPhysicalSize);
        addTearDown(tester.view.resetDevicePixelRatio);
        tester.binding.handleAppLifecycleStateChanged(
          AppLifecycleState.resumed,
        );
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(
              const MethodChannel('com.sanaa.agent/core'),
              (call) async {
                calls.add(call.method);
                if (call.method == 'requestMarketResearch')
                  return {
                    'queued': ['jiji'],
                    'blockers': [],
                  };
                return {
                  'ownerSummary': {
                    'headline': 'Fresh research needed for your products',
                    'nextAction':
                        'Collect matching offers. Your prices stay unchanged.',
                    'usefulComparisons': 0,
                    'freshOffers': 0,
                  },
                  'coverage': {
                    'comparedOfferings': 182,
                    'sufficientComparisons': 0,
                  },
                  'researchAvailability': [
                    {'source': 'Jiji', 'enabled': false, 'installed': true},
                  ],
                  'sources': [
                    {
                      'source': 'JIJI',
                      'listings': 52,
                      'recentListings': 0,
                      'lastObservedAt': 1,
                    },
                  ],
                  'researchNextSteps': [],
                  'totalListings': 52,
                };
              },
            );
        await tester.pumpWidget(
          MaterialApp(
            theme: ThemeData.dark(),
            home: MediaQuery(
              data: MediaQueryData(
                size: const Size(390, 844),
                textScaler: TextScaler.linear(scale),
              ),
              child: const MarketScreen(),
            ),
          ),
        );
        await tester.pump(const Duration(milliseconds: 150));
        expect(
          find.text('Fresh research needed for your products'),
          findsOneWidget,
        );
        await tester.scrollUntilVisible(
          find.text('Research now').hitTestable(),
          180,
          scrollable: find.byType(Scrollable).first,
        );
        await tester.tap(find.text('Research now'));
        await tester.pump();
        await tester.pump(const Duration(milliseconds: 100));
        expect(calls.where((c) => c == 'requestMarketResearch').length, 1);
        expect(
          calls.where((c) => c.toLowerCase().contains('setting')),
          isEmpty,
        );
        expect(find.textContaining('Research queued.'), findsOneWidget);
        expect(tester.takeException(), isNull);
        await tester.pumpWidget(const SizedBox());
      },
    );
  }
  testWidgets(
    'Price proposal starts blank and accepts an owner chosen increase',
    (tester) async {
      await tester.pumpWidget(
        MaterialApp(
          theme: ThemeData.dark(),
          home: const Scaffold(
            body: InsightSheet(
              kind: 'comparison',
              item: {'product': 'Printer', 'ourPriceUgx': 100000},
            ),
          ),
        ),
      );
      await tester.pump();
      await tester.scrollUntilVisible(
        find.byKey(const ValueKey('price-proposal')),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      expect(
        tester
            .widget<FilledButton>(find.byKey(const ValueKey('price-proposal')))
            .onPressed,
        isNull,
      );
      await tester.enterText(find.byType(TextField), '120000');
      await tester.pump();
      expect(
        tester
            .widget<FilledButton>(find.byKey(const ValueKey('price-proposal')))
            .onPressed,
        isNotNull,
      );
      expect(find.textContaining('UGX 100000 → UGX 120000'), findsOneWidget);
      expect(find.textContaining('12%'), findsNothing);
      await tester.pumpWidget(const SizedBox());
    },
  );
  testWidgets(
    'Doctor distinguishes a completed sweep from waiting for the next quiet window',
    (tester) async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(
            const MethodChannel('com.sanaa.agent/core'),
            (call) async => {
              'health': {
                'blockers': [],
                'historicalInquiryNotices': 12,
                'nightlyDoctor': {
                  'enabled': true,
                  'quietStart': '22:00',
                  'quietEnd': '06:00',
                  'timezone': 'Africa/Kampala',
                  'lastCheckReason': 'outside_quiet_hours',
                  'lastRunAt': 1792034181820,
                  'learnedBlockers': 3,
                  'clearedStaleWaits': 2,
                },
              },
              'issues': [],
              'resolved': [],
            },
          );
      await tester.pumpWidget(
        MaterialApp(theme: ThemeData.dark(), home: const DoctorScreen()),
      );
      await tester.pump(const Duration(milliseconds: 100));
      expect(find.text('Older WhatsApp notices (12)'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Overnight care'),
        150,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('Waiting for your quiet hours'), findsOneWidget);
      expect(find.textContaining('3 failure patterns saved'), findsOneWidget);
      expect(tester.takeException(), isNull);
      await tester.pumpWidget(const SizedBox());
    },
  );
  testWidgets(
    'Doctor never labels missing overnight settings as switched off',
    (tester) async {
      final pending = Completer<Map<String, dynamic>>();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(
            const MethodChannel('com.sanaa.agent/core'),
            (call) => pending.future,
          );
      await tester.pumpWidget(
        MaterialApp(theme: ThemeData.dark(), home: const DoctorScreen()),
      );
      await tester.pump();
      expect(find.text('Checking overnight-care settings…'), findsOneWidget);
      expect(
        find.text('Off · enable overnight care in Settings'),
        findsNothing,
      );
      pending.complete({
        'health': {
          'nightlyDoctor': {'enabled': false},
        },
        'issues': [],
        'resolved': [],
      });
      await tester.pump(const Duration(milliseconds: 100));
      expect(
        find.text('Off · enable overnight care in Settings'),
        findsOneWidget,
      );
      await tester.pumpWidget(const SizedBox());
    },
  );

  testWidgets('Doctor preserves customer cases without calling them answered', (
    tester,
  ) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          const MethodChannel('com.sanaa.agent/core'),
          (call) async => {
            'health': {
              'nightlyDoctor': {'enabled': true},
            },
            'issues': [],
            'resolved': [],
            'customerRecoveryUnassigned': 162,
            'customerRecovery': [
              {
                'customer': 'Customer',
                'request': 'Please confirm the price',
                'reason': 'Fresh context needed',
                'attempts': 3,
                'uncertain': true,
              },
            ],
          },
        );
    await tester.pumpWidget(
      MaterialApp(theme: ThemeData.dark(), home: const DoctorScreen()),
    );
    await tester.pump(const Duration(milliseconds: 100));
    await tester.scrollUntilVisible(
      find.text('1 customer conversations preserved'),
      150,
      scrollable: find.byType(Scrollable).first,
    );
    expect(
      find.textContaining('These requests are not marked answered'),
      findsOneWidget,
    );
    expect(
      find.textContaining('162 earlier customer attempts'),
      findsOneWidget,
    );
    expect(tester.takeException(), isNull);
    await tester.pumpWidget(const SizedBox());
  });
}
