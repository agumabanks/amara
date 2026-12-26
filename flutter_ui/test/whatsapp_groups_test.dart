import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/whatsapp_groups_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  testWidgets('returning from WhatsApp refreshes the group hold', (tester) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    var paused = false;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'whatsappGroupSettings');
      return [
        {
          'id': 'group',
          'name': 'Trade group',
          'promote': true,
          'promotionsReady': true,
          'paused': paused,
          'intervalMinutes': 60,
        },
      ];
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('0 need attention'), findsOneWidget);
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.inactive);
    paused = true;
    tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
    await tester.pumpAndSettle();
    expect(find.textContaining('1 need attention'), findsOneWidget);
  });

  testWidgets('exhausted recovery offers a read-only check', (tester) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'whatsappGroupSettings');
      return [
        {
          'id': 'held',
          'name': 'Trade group',
          'promote': true,
          'promotionsReady': true,
          'paused': true,
          'reasonCode': 'DEVICE_NOT_READY',
          'lastDispatchState': 'NOT_STARTED',
          'intervalMinutes': 60,
          'needsRecoveryReview': true,
        },
      ];
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('Four attempts failed.'), findsOneWidget);
    expect(find.textContaining('Amara will recheck'), findsNothing);
  });

  testWidgets('swipe removes only the confirmed directory entry', (
    tester,
  ) async {
    final ids = ['first', 'second'];
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'whatsappGroupSettings') {
        return ids.map((id) => {'id': id, 'name': 'Trade group'}).toList();
      }
      expect(call.method, 'removeWhatsappGroup');
      expect(call.arguments['id'], 'first');
      return ids.remove('first');
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    final row = find.byKey(const ValueKey('group-first'));
    for (final action in ['Cancel', 'Remove']) {
      await tester.ensureVisible(row);
      await tester.drag(row, const Offset(-650, 0));
      await tester.pumpAndSettle();
      expect(ids, ['first', 'second']);
      await tester.tap(find.text(action));
      await tester.pumpAndSettle();
    }
    expect(ids, ['second']);
    expect(row, findsNothing);
  });

  testWidgets(
    'same-name review sends the selected entry only after confirmation',
    (tester) async {
      final confirmations = <Map<dynamic, dynamic>>[];
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings') {
          return [
            {
              'id': 'first',
              'name': 'Trade group',
              'duplicateGroupId': 'second',
              'promote': true,
              'promotionsReady': false,
              'intervalMinutes': 120,
            },
            {
              'id': 'second',
              'name': 'Trade group',
              'duplicateGroupId': 'first',
              'promote': false,
              'intervalMinutes': 1440,
            },
          ];
        }
        if (call.method == 'confirmSameWhatsAppGroup') {
          confirmations.add(call.arguments as Map);
          return true;
        }
        throw StateError('Unexpected method ${call.method}');
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Manage group').first);
      await tester.pumpAndSettle();
      final compare = find.text('Compare same-name entries');
      await tester.ensureVisible(compare);
      await tester.pumpAndSettle();
      await tester.tap(compare);
      await tester.pumpAndSettle();
      expect(find.textContaining('Ads every 120 minutes'), findsOneWidget);
      await tester.tap(find.text('Different chats or unsure'));
      await tester.pumpAndSettle();
      expect(confirmations, isEmpty);
      await tester.ensureVisible(compare);
      await tester.pumpAndSettle();
      await tester.tap(compare);
      await tester.pumpAndSettle();
      await tester.tap(find.textContaining('Ads every 120 minutes'));
      await tester.pumpAndSettle();
      expect(confirmations.single, {
        'keepId': 'first',
        'duplicateId': 'second',
        'name': 'Trade group',
        'confirmedSameConversation': true,
      });
    },
  );

  testWidgets(
    'paused publishing shows the reason, disables bulk sends and supports group search',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final calls = <String>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            calls.add(call.method);
            if (call.method == 'whatsappGroupSettings') {
              return ['First group', 'Second group']
                  .map(
                    (name) => {
                      'id': name,
                      'name': name,
                      'promote': true,
                      'promotionsReady': true,
                      'publicationPaused': true,
                      'intervalMinutes': 60,
                    },
                  )
                  .toList();
            }
            fail('Unexpected write: ${call.method}');
          });
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Ad publishing is paused'), findsOneWidget);
      final button = tester.widget<FilledButton>(
        find
            .ancestor(
              of: find.text('Post to all allowed groups'),
              matching: find.byWidgetPredicate(
                (widget) => widget is FilledButton,
              ),
            )
            .first,
      );
      expect(button.onPressed, isNull);
      await tester.enterText(
        find.widgetWithText(TextField, 'Find a group'),
        'second',
      );
      await tester.pumpAndSettle();
      expect(find.text('First group'), findsNothing);
      await tester.ensureVisible(find.text('Second group'));
      expect(find.text('Second group'), findsOneWidget);
      expect(calls, ['whatsappGroupSettings']);
    },
  );
  testWidgets(
    'destination and delivery holds are visible without calling them delivered',
    (tester) async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method != 'whatsappGroupSettings')
              throw StateError('No publication during status display');
            return [
              {
                'id': 'duplicate',
                'name': 'Ambiguous group',
                'promote': true,
                'promotionsReady': false,
                'directoryMatchCount': 2,
                'intervalMinutes': 60,
              },
              {
                'id': 'unknown',
                'name': 'Unresolved group',
                'promote': true,
                'promotionsReady': true,
                'paused': true,
                'promotionState': 'DELIVERY_REVIEW',
                'intervalMinutes': 60,
              },
            ];
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Destination needs review'), findsOneWidget);
      expect(find.text('No confirmed delivery recorded'), findsWidgets);
      expect(find.textContaining('0 ready for their schedule'), findsOneWidget);
      await tester.drag(find.byType(ListView).first, const Offset(0, -300));
      await tester.pumpAndSettle();
      expect(find.text('Delivery unknown · held'), findsOneWidget);
      expect(find.text('Interval posting enabled'), findsNothing);
    },
  );
  testWidgets(
    'device blockers show safe recovery and uncertain ads never promise a retry',
    (tester) async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method != 'whatsappGroupSettings') {
              throw StateError(
                'Status display must not send or change group settings',
              );
            }
            return [
              {
                'id': 'device',
                'name': 'Device group',
                'promote': true,
                'promotionsReady': true,
                'paused': true,
                'reasonCode': 'DEVICE_NOT_READY',
                'lastDispatchState': 'NOT_STARTED',
                'intervalMinutes': 60,
                'nextRecoveryAt':
                    DateTime.now().millisecondsSinceEpoch + 60_000,
              },
              {
                'id': 'uncertain',
                'name': 'Uncertain group',
                'promote': true,
                'promotionsReady': true,
                'paused': true,
                'reasonCode': 'DISPATCH_UNCERTAIN',
                'lastDispatchState': 'UNCERTAIN',
                'promotionState': 'DELIVERY_REVIEW',
                'intervalMinutes': 60,
              },
            ];
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('No ad was sent. Amara will recheck WhatsApp'),
        findsOneWidget,
      );
      expect(
        find.textContaining('Next read-only recovery check:'),
        findsOneWidget,
      );
      await tester.drag(find.byType(ListView).first, const Offset(0, -350));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('Delivery is uncertain. Amara will not resend'),
        findsOneWidget,
      );
    },
  );
  testWidgets(
    'fresh campaign requires acknowledgment and binds the selected group',
    (tester) async {
      final restarts = <Map<dynamic, dynamic>>[];
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'whatsappGroupSettings') {
              return [
                {
                  'id': 'naalya',
                  'name': 'Naalya E-Trade',
                  'listen': true,
                  'reply': true,
                  'promote': true,
                  'paused': true,
                  'intervalMinutes': 120,
                },
              ];
            }
            if (call.method == 'startFreshWhatsAppGroupCampaign') {
              restarts.add(call.arguments as Map);
            }
            return true;
          });
      addTearDown(
        () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
            .setMockMethodCallHandler(channel, null),
      );
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Manage group').first);
      await tester.pumpAndSettle();
      final fresh = find.text('Start fresh ads');
      await tester.ensureVisible(fresh);
      await tester.pumpAndSettle();
      await tester.tap(fresh);
      await tester.pumpAndSettle();
      expect(
        find.textContaining('keeping old receipts unknown'),
        findsOneWidget,
      );
      expect(restarts, isEmpty);
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(restarts, isEmpty);
      await tester.tap(fresh);
      await tester.pumpAndSettle();
      await tester.tap(find.text('Start fresh'));
      await tester.pumpAndSettle();
      expect(restarts.single, {'id': 'naalya', 'acknowledgeUnknown': true});
    },
  );
  testWidgets('bulk reset is explicit and reports queue admission', (
    tester,
  ) async {
    final calls = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls.add(call);
          if (call.method == 'whatsappGroupSettings')
            return [
              {
                'id': 'allowed',
                'name': 'Allowed group',
                'promote': true,
                'promotionsReady': true,
                'intervalMinutes': 30,
              },
              {
                'id': 'off',
                'name': 'Disabled group',
                'promote': false,
                'intervalMinutes': 1440,
              },
            ];
          if (call.method == 'postToAllowedWhatsAppGroups')
            return {'queued': 1, 'existing': 0, 'blocked': 0, 'full': 0};
          throw StateError('Unexpected mutation: ${call.method}');
        });
    addTearDown(
      () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null),
    );
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.text('1 allowed · 0 need attention'), findsOneWidget);
    await tester.tap(find.text('Reset and post now'));
    await tester.pumpAndSettle();
    expect(
      calls.where((c) => c.method == 'postToAllowedWhatsAppGroups'),
      isEmpty,
    );
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(
      calls.where((c) => c.method == 'postToAllowedWhatsAppGroups'),
      isEmpty,
    );
    await tester.tap(find.text('Reset and post now'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Start posting'));
    await tester.pumpAndSettle();
    expect(
      calls
          .singleWhere((c) => c.method == 'postToAllowedWhatsAppGroups')
          .arguments,
      {'reset': true},
    );
    expect(find.textContaining('Queued is not delivered'), findsOneWidget);
  });
  testWidgets('legacy self entry cannot be enabled as a promotion group', (
    tester,
  ) async {
    final mutations = <MethodCall>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'whatsappGroupSettings')
            return [
              {
                'id': 'self',
                'name': 'You',
                'promote': false,
                'unsupportedDestination': true,
                'promotionsReady': false,
                'intervalMinutes': 1440,
              },
            ];
          mutations.add(call);
          return true;
        });
    addTearDown(
      () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, null),
    );
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.text('0 allowed · 0 need attention'), findsOneWidget);
    expect(find.text('Not a group destination'), findsOneWidget);
    await tester.tap(find.text('Manage group'));
    await tester.pumpAndSettle();
    final control = find.widgetWithText(SwitchListTile, 'Post ads');
    expect(tester.widget<SwitchListTile>(control).onChanged, isNull);
    expect(mutations, isEmpty);
  });
  testWidgets('same-name group switches save the selected identity', (
    tester,
  ) async {
    final updates = <Map<dynamic, dynamic>>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'whatsappGroupSettings') {
            return ['group-first', 'group-second']
                .map(
                  (id) => {
                    'id': id,
                    'name': 'Same group',
                    'listen': false,
                    'reply': false,
                    'promote': false,
                    'intervalMinutes': 1440,
                    'originVerified': true,
                    'promotionsReady': false,
                  },
                )
                .toList();
          }
          if (call.method == 'updateWhatsappGroup') {
            updates.add(call.arguments as Map);
          }
          return true;
        });
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.text('WhatsApp groups'), findsOneWidget);
    await tester.tap(find.text('Manage group').first);
    await tester.pumpAndSettle();
    await tester.ensureVisible(
      find.widgetWithText(SwitchListTile, 'Listen').first,
    );
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(SwitchListTile, 'Listen').first);
    await tester.pumpAndSettle();
    expect(updates.single['id'], 'group-first');
    expect(updates.single['field'], 'listen');
    expect(updates.single['value'], true);
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
  testWidgets('paused promotions resume only the selected group', (
    tester,
  ) async {
    final updates = <Map<dynamic, dynamic>>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'whatsappGroupSettings') {
            return [
              {
                'id': 'paused-group',
                'name': 'Checked group',
                'listen': true,
                'reply': false,
                'promote': true,
                'paused': true,
                'lastReason': 'WhatsApp returned no matching recipient.',
                'intervalMinutes': 60,
              },
            ];
          }
          if (call.method == 'updateWhatsappGroup') {
            updates.add(call.arguments as Map);
          }
          return true;
        });
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Manage group').first);
    await tester.pumpAndSettle();
    expect(find.textContaining('no matching recipient'), findsOneWidget);
    final resume = find.text('Resume ads');
    await tester.ensureVisible(resume);
    await tester.pumpAndSettle();
    await tester.tap(resume);
    await tester.pumpAndSettle();
    expect(updates.single, {
      'id': 'paused-group',
      'field': 'resume',
      'value': true,
    });
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
  });
  testWidgets(
    'manual batch shows every group and refreshes verified and held results',
    (tester) async {
      var requested = false;
      var reads = 0;
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings') {
          reads++;
          return [
            {
              'id': 'first',
              'name': 'First group',
              'promote': true,
              'promotionsReady': true,
              'requestStatus': requested
                  ? (reads > 2 ? 'COMPLETED' : 'PENDING')
                  : '',
              'requestEffectState': requested && reads > 2 ? 'VERIFIED' : '',
            },
            {
              'id': 'held',
              'name': 'Held group',
              'promote': true,
              'promotionsReady': true,
              'paused': true,
              'promotionState': 'DELIVERY_REVIEW',
            },
          ];
        }
        if (call.method == 'postToAllowedWhatsAppGroups') {
          requested = true;
          expect(call.arguments, {'reset': false});
          return {
            'queued': 1,
            'existing': 0,
            'blocked': 0,
            'held': 1,
            'full': 0,
            'destinations': [
              {
                'id': 'first',
                'name': 'First group',
                'state': 'queued',
                'detail': 'Waiting for the phone',
              },
              {
                'id': 'held',
                'name': 'Held group',
                'state': 'held',
                'detail': 'Earlier delivery needs review before another ad',
              },
            ],
          };
        }
        throw StateError('Unexpected mutation ${call.method}');
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Post to all allowed groups'));
      await tester.pumpAndSettle();
      expect(requested, isFalse);
      await tester.tap(find.text('Start posting'));
      await tester.pumpAndSettle();
      expect(find.text('Posting request'), findsOneWidget);
      expect(find.text('Promotion queued'), findsWidgets);
      expect(
        find.text('Earlier delivery needs review before another ad'),
        findsOneWidget,
      );
      expect(find.text('Delivery verified'), findsNothing);
      await tester.pump(const Duration(seconds: 4));
      await tester.pumpAndSettle();
      expect(find.text('Delivery verified'), findsWidgets);
      await tester.pumpWidget(const SizedBox());
    },
  );

  testWidgets('completed tasks with unknown effects never claim delivery', (
    tester,
  ) async {
    final messenger =
        TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
    messenger.setMockMethodCallHandler(
      channel,
      (call) async => [
        {
          'id': 'unknown',
          'name': 'Unknown group',
          'promote': true,
          'promotionsReady': true,
          'requestStatus': 'COMPLETED',
          'requestEffectState': 'UNCERTAIN',
        },
      ],
    );
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.text('Delivery unverified · do not resend'), findsOneWidget);
    expect(find.text('Ready'), findsNothing);
    expect(find.textContaining('1 need attention'), findsOneWidget);
    await tester.tap(find.text('Review'));
    await tester.pumpAndSettle();
    expect(find.text('Unknown group'), findsOneWidget);
    expect(find.text('Delivery verified'), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });
}
