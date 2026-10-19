import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/market/market_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );
  testWidgets(
    'saved campaign outcomes replies and sourcing remain available without action',
    (tester) async {
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            return {
              'sources': [],
              'growth': {
                'promotionOutcomes': {'VERIFIED': 3, 'UNCERTAIN': 2},
                'replyOutcomes': [
                  {
                    'count': 4,
                    'outcome': 'VERIFIED',
                    'averageLatencySeconds': 17,
                  },
                ],
                'sourcingBriefs': [
                  {
                    'category': 'Printer supplies',
                    'evidence': 'Saved offer evidence',
                    'action': 'Review stock',
                  },
                ],
                'revenueStatus': 'No recorded sales',
              },
              'opportunities': [
                {
                  'type': 'STOCK_REVIEW',
                  'description': 'Review saved printer offers',
                },
              ],
            };
          });
      await tester.pumpWidget(const MaterialApp(home: MarketScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Growth & campaign results').hitTestable(),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Growth & campaign results'));
      await tester.pumpAndSettle();
      expect(find.text('VERIFIED: 3 · UNCERTAIN: 2'), findsOneWidget);
      expect(find.text('Replies: 4 VERIFIED'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Printer supplies').hitTestable(),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.textContaining('Saved offer evidence'), findsOneWidget);
      await tester.scrollUntilVisible(
        find.text('Market opportunities').hitTestable(),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Market opportunities'));
      await tester.pumpAndSettle();
      expect(find.text('Review saved printer offers'), findsOneWidget);
      expect(calls.where((c) => c != 'marketDashboard'), isEmpty);
      await tester.pumpWidget(const SizedBox());
    },
  );
  testWidgets(
    'using a suggested query prepares input without requesting research',
    (tester) async {
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            return {
              'sources': [],
              'researchNextSteps': [
                {
                  'offering': 'Printer',
                  'query': 'Receipt printer',
                  'recentComparableOffers': 0,
                },
              ],
            };
          });
      await tester.pumpWidget(const MaterialApp(home: MarketScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Use query').hitTestable(),
        180,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Use query'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.byType(TextField).hitTestable(),
        -180,
        scrollable: find.byType(Scrollable).first,
      );
      expect(
        tester.widget<TextField>(find.byType(TextField)).controller!.text,
        'Receipt printer',
      );
      expect(calls.where((c) => c == 'requestMarketResearch'), isEmpty);
      await tester.pumpWidget(const SizedBox());
    },
  );
}
