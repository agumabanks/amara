import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/whatsapp_ai_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  Map<String, dynamic> status() => {
    'mode': 'shared',
    'model': 'example/model',
    'reserved': <String>[],
    'replyKeyCount': 2,
    'generalKeyCount': 2,
    'waitMs': 0,
    'allRejected': false,
    'dedicatedKeyStored': false,
    'available': [
      {'id': 'primary-alias', 'label': 'Configured key 1'},
      {'id': 'backup-alias', 'label': 'Configured key 2'},
    ],
  };
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );
  testWidgets(
    'reserving a key sends only its alias and does not run a model probe',
    (tester) async {
      Map? saved;
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            if (call.method == 'whatsAppAiSettings')
              return jsonEncode(status());
            if (call.method == 'saveWhatsAppAiSettings') {
              saved = call.arguments as Map;
              return jsonEncode({
                ...status(),
                'mode': 'reserved',
                'reserved': ['backup-alias'],
                'replyKeyCount': 1,
                'generalKeyCount': 1,
              });
            }
            fail('Unexpected provider or message action: ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: WhatsAppAiScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Shared pool'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Reserve configured keys for WhatsApp').last);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Configured key 2'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Save reply AI settings'),
        250,
        scrollable: find
            .descendant(
              of: find.byType(ListView),
              matching: find.byType(Scrollable),
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save reply AI settings'));
      await tester.pumpAndSettle();
      expect(saved!['reserved'], ['backup-alias']);
      expect(saved!['mode'], 'reserved');
      expect(saved!.containsKey('newKeys'), false);
      expect(calls, isNot(contains('testWhatsAppAi')));
    },
  );
  testWidgets(
    'dedicated key input is obscured and never returned in refreshed status',
    (tester) async {
      Map? saved;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'whatsAppAiSettings')
              return jsonEncode(status());
            if (call.method == 'saveWhatsAppAiSettings') {
              saved = call.arguments as Map;
              return jsonEncode({
                ...status(),
                'mode': 'dedicated',
                'dedicatedKeyStored': true,
                'replyKeyCount': 1,
              });
            }
            fail('Unexpected method ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: WhatsAppAiScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Shared pool'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Dedicated WhatsApp keys').last);
      await tester.pumpAndSettle();
      final keyField = find.byWidgetPredicate(
        (w) =>
            w is TextField && w.decoration?.labelText == 'Dedicated Groq key',
      );
      expect(tester.widget<TextField>(keyField).obscureText, true);
      await tester.enterText(keyField, 'synthetic-dedicated-key-00000000');
      await tester.scrollUntilVisible(
        find.text('Save reply AI settings'),
        250,
        scrollable: find
            .descendant(
              of: find.byType(ListView),
              matching: find.byType(Scrollable),
            )
            .first,
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save reply AI settings'));
      await tester.pumpAndSettle();
      expect(saved!['newKeys'], 'synthetic-dedicated-key-00000000');
      final inputs = tester
          .widgetList<TextField>(find.byType(TextField))
          .where((w) => w.obscureText);
      for (final input in inputs) expect(input.controller!.text, isEmpty);
    },
  );
}
