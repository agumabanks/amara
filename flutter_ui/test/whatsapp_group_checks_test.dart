import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/whatsapp_groups_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final cases = <String, (dynamic, String)>{
    'fresh admission': (
      {'status': 'queued'},
      'Read-only group check queued. Refresh for its result.',
    ),
    'existing check': (
      {'status': 'already_known'},
      'A check already exists for this group. Refresh for its result.',
    ),
    'unconfirmed response': (
      false,
      'Group check was not confirmed. Refresh before trying again.',
    ),
    'unknown response': (
      {'status': 'unexpected'},
      'Group check was not confirmed. Refresh before trying again.',
    ),
    'permission': (
      PlatformException(code: 'GROUP_ACCESS', message: 'private raw detail'),
      'Group monitoring permission is required. Review this group’s permissions.',
    ),
    'ambiguous identity': (
      PlatformException(code: 'GROUP_AMBIGUOUS', message: 'private raw detail'),
      'Group identity is ambiguous. Review the saved group entry.',
    ),
    'owner paused': (
      PlatformException(code: 'GROUP_PAUSED', message: 'private raw detail'),
      'Amara is paused; the group check was not queued.',
    ),
    'capacity': (
      PlatformException(code: 'QUEUE_FULL', message: 'private raw detail'),
      'Work queue is full; the group check was not queued. Review pending work.',
    ),
    'unknown error': (
      PlatformException(code: 'UNEXPECTED', message: 'private raw detail'),
      'Group check is unavailable. Refresh and try again.',
    ),
  };
  for (final entry in cases.entries) {
    testWidgets(
      'group check reports ${entry.key} without changing permissions',
      (tester) async {
        final calls = <MethodCall>[];
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, (call) async {
              calls.add(call);
              if (call.method == 'whatsappGroupSettings') {
                return [
                  {
                    'id': 'selected-group',
                    'name': 'Synthetic test group',
                    'listen': true,
                    'reply': false,
                    'promote': false,
                    'intervalMinutes': 1440,
                  },
                ];
              }
              if (call.method == 'checkWhatsappGroup') {
                if (entry.value.$1 is PlatformException) throw entry.value.$1;
                return entry.value.$1;
              }
              throw StateError('Unexpected mutation: ${call.method}');
            });
        addTearDown(
          () => TestDefaultBinaryMessengerBinding
              .instance
              .defaultBinaryMessenger
              .setMockMethodCallHandler(channel, null),
        );
        await tester.pumpWidget(
          const MaterialApp(home: WhatsAppGroupsScreen()),
        );
        await tester.pumpAndSettle();
        await tester.tap(find.text('Manage group').first);
        await tester.pumpAndSettle();
        final button = find.text('Check exact group · no send');
        await tester.ensureVisible(button);
        await tester.pumpAndSettle();
        await tester.tap(button);
        await tester.pumpAndSettle();
        expect(find.text(entry.value.$2), findsOneWidget);
        expect(find.textContaining('private raw detail'), findsNothing);
        expect(calls.map((c) => c.method), [
          'whatsappGroupSettings',
          'checkWhatsappGroup',
        ]);
        expect(calls.last.arguments, {'id': 'selected-group'});
      },
    );
  }
}
