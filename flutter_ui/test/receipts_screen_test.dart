import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/receipts/receipts_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  Map<String, dynamic> row({String outcome = 'verified'}) => {
    'idempotency_key': 'synthetic-key',
    'outcome': outcome,
    'capability': 'reply_whatsapp',
    'updated_at': 1000,
    'target': 'Synthetic destination',
    'evidence': 'Synthetic retained proof',
    'content_hash': 'synthetic-hash',
  };
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );
  testWidgets(
    'shell appears while records are pending with no false empty state',
    (tester) async {
      final pending = Completer<List<dynamic>>();
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) => pending.future);
      await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
      await tester.pump();
      expect(find.text('What Amara did'), findsOneWidget);
      expect(find.text('Checking your records…'), findsOneWidget);
      expect(find.text('No saved records match this view.'), findsNothing);
      pending.complete([]);
      await tester.pumpAndSettle();
      expect(find.text('No saved records match this view.'), findsOneWidget);
    },
  );
  testWidgets('read error is visible not empty and retry can recover', (
    tester,
  ) async {
    var reads = 0;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (++reads == 1)
            throw PlatformException(
              code: 'PRIVATE',
              message: 'PRIVATE_RAW_ERROR',
            );
          return [row()];
        });
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.pumpAndSettle();
    expect(
      find.textContaining('does not mean there were no actions'),
      findsOneWidget,
    );
    expect(find.textContaining('PRIVATE_RAW_ERROR'), findsNothing);
    expect(find.text('No saved records match this view.'), findsNothing);
    await tester.tap(find.text('Try again'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Confirmed by a receipt'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('WhatsApp reply'), findsOneWidget);
  });
  testWidgets(
    'history loads only on explicit details and failed history remains visible',
    (tester) async {
      var histories = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'receiptHistory') {
              histories++;
              if (histories == 1) throw PlatformException(code: 'UNAVAILABLE');
              return [
                {
                  'at': 1000,
                  'outcome': 'held',
                  'evidence': 'Earlier retained proof',
                },
              ];
            }
            return [row()];
          });
      await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
      await tester.pumpAndSettle();
      expect(histories, 0);
      await tester.scrollUntilVisible(
        find.text('Record details'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.pumpAndSettle();
      await Scrollable.ensureVisible(
        tester.element(find.text('Record details')),
        alignment: 0.5,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Record details'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Try history again'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(histories, 1);
      expect(find.textContaining('Existing evidence is kept'), findsOneWidget);
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Try history again'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Try history again'));
      await tester.pumpAndSettle();
      expect(histories, 2);
      await tester.scrollUntilVisible(
        find.textContaining('Earlier retained proof'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.textContaining('Earlier retained proof'), findsOneWidget);
      await tester.pump();
      expect(histories, 2);
    },
  );
  testWidgets('late earlier filter read cannot replace the latest view', (
    tester,
  ) async {
    final first = Completer<List<dynamic>>();
    var reads = 0;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (++reads == 1) return first.future;
          return [row(outcome: 'uncertain')];
        });
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.pump();
    await tester.tap(find.text('All apps'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('YouTube').last);
    await tester.pumpAndSettle();
    first.complete([row()]);
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Result unknown'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Confirmed by a receipt'), findsNothing);
    expect(find.text('Result unknown'), findsOneWidget);
  });
  testWidgets('policy hold says owner review without a clear or resend control', (
    tester,
  ) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(
          channel,
          (call) async => [row(outcome: 'held')],
        );
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.textContaining('Keep policy holds in place'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(
      find.textContaining(
        'Never appeal, start training, dismiss a notice or repost removed content',
      ),
      findsOneWidget,
    );
    expect(find.text('Waiting for review'), findsOneWidget);
    expect(find.text('Retry send'), findsNothing);
  });
  testWidgets(
    'narrow large-text screen scrolls without overflow and unknown state is not success',
    (tester) async {
      tester.view.physicalSize = const Size(320, 700);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(
            channel,
            (call) async => [
              {
                ...row(outcome: 'future_status'),
                'capability': 'unknown_future_action',
              },
            ],
          );
      await tester.pumpWidget(
        MaterialApp(
          builder: (context, child) => MediaQuery(
            data: MediaQuery.of(
              context,
            ).copyWith(textScaler: const TextScaler.linear(2)),
            child: child!,
          ),
          home: const ReceiptsScreen(),
        ),
      );
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Needs owner review'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(find.text('Other recorded work'), findsOneWidget);
      expect(tester.takeException(), isNull);
      expect(find.text('Confirmed by a receipt'), findsNothing);
    },
  );
  testWidgets('timeout shows unavailable instead of empty', (tester) async {
    final pending = Completer<List<dynamic>>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) => pending.future);
    await tester.pumpWidget(const MaterialApp(home: ReceiptsScreen()));
    await tester.pump(const Duration(seconds: 11));
    await tester.pump();
    expect(
      find.textContaining('does not mean there were no actions'),
      findsOneWidget,
    );
    expect(find.text('No saved records match this view.'), findsNothing);
    pending.complete([]);
    await tester.pumpAndSettle();
    expect(
      find.textContaining('does not mean there were no actions'),
      findsOneWidget,
    );
  });
}
