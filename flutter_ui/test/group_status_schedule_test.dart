import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/whatsapp_groups_screen.dart';

void main() {
  testWidgets(
    'Status schedule edits do not change chat cadence or turn uncertainty into confirmation',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      tester.view.physicalSize = const Size(950, 3800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      var minutes = 180;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings') {
          return [
            {
              'id': 'trade',
              'name': 'Trade group',
              'promote': true,
              'promotionsReady': true,
              'paused': false,
              'intervalMinutes': 60,
              'statusAssigned': true,
              'statusEnabled': true,
              'statusFolderReady': true,
              'groupStatusMinutes': minutes,
              'statusReceipt': 'UNCERTAIN',
              'statusLastAt': 123000,
              'statusUnknown': 1,
              'statusMissing': 'viewer',
              'statusReference': '12345678-abcd',
              'statusConfirmed': 2,
            },
          ];
        }
        expect(call.method, 'updateWhatsappGroup');
        expect(call.arguments, {
          'id': 'trade',
          'field': 'groupStatusMinutes',
          'value': 300,
        });
        minutes = 300;
        return true;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Manage group'));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('2 confirmed · 1 unconfirmed'),
        findsOneWidget,
      );
      expect(find.textContaining('Unconfirmed. This video'), findsOneWidget);
      expect(find.textContaining('published update in your viewer'), findsOneWidget);
      expect(find.text('Reference 12345678-abcd'), findsOneWidget);
      await tester.tap(find.text('Every 3 hours'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Every 5 hours').last);
      await tester.pumpAndSettle();
      expect(minutes, 300);
      expect(find.text('Every 5 hours'), findsOneWidget);
    },
  );
}
