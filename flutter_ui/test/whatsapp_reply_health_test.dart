import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/widgets/whatsapp_reply_health_card.dart';
import 'package:sanaa_agent_ui/screens/settings/settings_screen.dart';

void main() {
  testWidgets(
    'missing observations stay unavailable instead of showing success',
    (tester) async {
      await tester.pumpWidget(
        const MaterialApp(home: Scaffold(body: WhatsAppReplyHealthCard())),
      );
      expect(find.text('Reply history unavailable.'), findsOneWidget);
      expect(find.textContaining('Replies verified:'), findsNothing);
      expect(find.textContaining('Median verified reply:'), findsNothing);
    },
  );

  testWidgets('shows separate outcomes, waiting and measured latency', (
    tester,
  ) async {
    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: WhatsAppReplyHealthCard(
            snapshot: {
              'available': true,
              'observed': 12,
              'verifiedReplies': 5,
              'alreadyAnswered': 2,
              'waiting': 2,
              'needsReview': 1,
              'policyHeld': 1,
              'noReplyNeeded': 1,
              'ownerArchived': 0,
              'overdueWaiting': 1,
              'oldestWaitingMs': 90000,
              'latencySamples': 5,
              'medianReplyMs': 31000,
            },
          ),
        ),
      ),
    );
    expect(find.text('Replies verified: 5'), findsOneWidget);
    expect(find.text('Already answered: 2'), findsOneWidget);
    expect(find.text('Need review: 1'), findsOneWidget);
    expect(find.textContaining('1 waiting over a minute'), findsOneWidget);
    expect(find.textContaining('31.0 sec from 5 replies'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('empty window has no fabricated response time', (tester) async {
    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: WhatsAppReplyHealthCard(
            snapshot: {
              'available': true,
              'observed': 0,
              'latencySamples': 0,
              'medianReplyMs': -1,
            },
          ),
        ),
      ),
    );
    expect(find.text('0 direct messages observed'), findsOneWidget);
    expect(
      find.text('No verified reply-time samples in this window.'),
      findsOneWidget,
    );
    expect(find.textContaining('Median verified reply:'), findsNothing);
  });

  testWidgets('missing latency stays unknown even when a sample count exists', (
    tester,
  ) async {
    await tester.pumpWidget(
      const MaterialApp(
        home: Scaffold(
          body: WhatsAppReplyHealthCard(
            snapshot: {'available': true, 'observed': 2, 'latencySamples': 2},
          ),
        ),
      ),
    );
    expect(find.textContaining('Median verified reply:'), findsNothing);
  });

  testWidgets(
    'reply health loads while unrelated settings history is blocked',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final history = Completer<Map<String, dynamic>>();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'amaraSettings') {
              if ((call.arguments as Map?)?['detailsOnly'] == true)
                return history.future;
              return <String, dynamic>{};
            }
            if (call.method == 'whatsAppReplyHealth') {
              return {
                'available': true,
                'observed': 3,
                'verifiedReplies': 2,
                'needsReview': 1,
                'latencySamples': 2,
                'medianReplyMs': 30000,
              };
            }
            return true;
          });
      await tester.pumpWidget(const MaterialApp(home: SettingsScreen()));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('WhatsApp Autopilot'), 250, scrollable: find.byType(Scrollable).first);
      await Scrollable.ensureVisible(
        tester.element(find.text('WhatsApp Autopilot')),
        alignment: 0.25,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('WhatsApp Autopilot'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('Reply health and AI'), 180, scrollable: find.byType(Scrollable).first);
      await Scrollable.ensureVisible(tester.element(find.text('Reply health and AI')), alignment: 0.4);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Reply health and AI'));
      await tester.pumpAndSettle();
      expect(find.text('Replies verified: 2'), findsOneWidget);
      expect(find.text('Need review: 1'), findsOneWidget);
      history.complete({
        'whatsAppReplyHealth': {'available': false},
      });
      await tester.pumpAndSettle();
      expect(find.text('Replies verified: 2'), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null);
    },
  );

  testWidgets('reply history refreshes without requesting other module data', (
    tester,
  ) async {
    const channel = MethodChannel('com.sanaa.agent/core');
    var reads = 0;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          expect(call.method, 'whatsAppReplyHealth');
          reads++;
          return {'available': true, 'observed': reads, 'latencySamples': 0};
        });
    await tester.pumpWidget(
      const MaterialApp(home: Scaffold(body: WhatsAppReplyHealthSection())),
    );
    await tester.pumpAndSettle();
    expect(find.text('1 direct messages observed'), findsOneWidget);
    await tester.tap(find.text('Refresh reply health'));
    await tester.pumpAndSettle();
    expect(find.text('2 direct messages observed'), findsOneWidget);
    expect(reads, 2);
    await tester.pumpWidget(const SizedBox());
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
}
