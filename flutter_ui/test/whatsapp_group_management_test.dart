import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/whatsapp_groups_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  testWidgets('older unresolved deliveries override stale pre-send guidance', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(900, 2000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'whatsappGroupSettings') {
        return [
          for (final state in ['VERIFIED', 'NOT_STARTED'])
            {
              'id': state,
              'name': 'Held $state group',
              'promote': true,
              'promotionsReady': true,
              'paused': true,
              'promotionState': 'DELIVERY_REVIEW',
              'deliveryReviewRequired': true,
              'lastDispatchState': state,
              'reasonCode': 'DEVICE_NOT_READY',
            },
        ];
      }
      if (call.method == 'whatsappGroupDiscovery') return {'groups': []};
      throw StateError('Unexpected write during status review ${call.method}');
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('2 await delivery review'), findsOneWidget);
    expect(find.text('Delivery unknown · held'), findsNWidgets(2));
    expect(
      find.text(
        'An earlier ad has an unresolved delivery record. Review that result before another ad can be sent.',
      ),
      findsNWidgets(2),
    );
    expect(find.textContaining('No ad was sent.'), findsNothing);
  });

  testWidgets(
    'dedicated discovery scans groups only and adds the selected group without granting permissions',
    (tester) async {
      final calls = <MethodCall>[];
      var scanned = false;
      var added = false;
      Map<String, dynamic> snapshot() => {
        'at': scanned ? 1000 : 0,
        'fresh': true,
        'complete': false,
        'groups': scanned
            ? [
                {'name': 'Trade group', 'state': added ? 'managed' : 'new'},
                {'name': 'Other group', 'state': 'review'},
              ]
            : [],
      };
      messenger.setMockMethodCallHandler(channel, (call) async {
        calls.add(call);
        switch (call.method) {
          case 'whatsappGroupSettings':
            return added
                ? [
                    {'id': 'trade', 'name': 'Trade group', 'promote': false},
                  ]
                : [];
          case 'whatsappGroupDiscovery':
            return snapshot();
          case 'discoverWhatsAppGroups':
            scanned = true;
            return snapshot();
          case 'addDiscoveredWhatsAppGroup':
            expect(call.arguments, {'name': 'Trade group'});
            added = true;
            return {'id': 'trade'};
          default:
            throw StateError(
              'Unexpected contact import or permission change ${call.method}',
            );
        }
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Discover'));
      await tester.pumpAndSettle();
      expect(scanned, isFalse);
      await tester.tap(find.text('Discover groups'));
      await tester.pumpAndSettle();
      expect(find.textContaining('partial scan'), findsOneWidget);
      await tester.ensureVisible(find.text('Add').first);
      await tester.pumpAndSettle();
      expect(added, isFalse);
      await tester.tap(find.text('Add').first);
      await tester.pumpAndSettle();
      expect(added, isTrue);
      await tester.tap(find.text('Manage').last);
      await tester.pumpAndSettle();
      expect(find.text('Trade group'), findsWidgets);
      expect(find.text('Promotions off'), findsOneWidget);
      expect(
        calls.where(
          (c) =>
              c.method == 'setAmaraSetting' ||
              c.method == 'updateWhatsappGroup' ||
              c.method == 'discoverAllContacts',
        ),
        isEmpty,
      );
    },
  );

  testWidgets('manual addition is explicit and cancellation saves nothing', (
    tester,
  ) async {
    final additions = <MethodCall>[];
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'whatsappGroupSettings') return [];
      if (call.method == 'whatsappGroupDiscovery') return {'groups': []};
      if (call.method == 'addWhatsAppGroupByName') {
        additions.add(call);
        return {'id': 'new'};
      }
      throw StateError('Unexpected method ${call.method}');
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Discover'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Add by name'));
    await tester.pumpAndSettle();
    await tester.enterText(
      find.widgetWithText(TextField, 'Full group name'),
      'Exact group title',
    );
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(additions, isEmpty);
    await tester.tap(find.text('Add by name'));
    await tester.pumpAndSettle();
    expect(find.textContaining('replies and ads off'), findsOneWidget);
    await tester.enterText(
      find.widgetWithText(TextField, 'Full group name'),
      ' Exact group title ',
    );
    await tester.tap(find.text('Add group'));
    await tester.pumpAndSettle();
    expect(additions.single.arguments, {'name': 'Exact group title'});
  });

  testWidgets(
    'tablet saved names lead to management without a new identity grant',
    (tester) async {
      final calls = <MethodCall>[];
      messenger.setMockMethodCallHandler(channel, (call) async {
        calls.add(call);
        if (call.method == 'whatsappGroupSettings')
          return [
            {'id': 'saved', 'name': 'Saved trade group', 'promote': false},
          ];
        if (call.method == 'whatsappGroupDiscovery')
          return {
            'at': 1000,
            'fresh': true,
            'complete': false,
            'groups': [
              {
                'name': 'Saved trade group',
                'state': 'managed',
                'observedGroup': false,
              },
            ],
          };
        throw StateError(
          'Unexpected permission or discovery write ${call.method}',
        );
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Discover'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.textContaining('Saved name visible'));
      expect(
        find.textContaining('group identity is checked before posting'),
        findsOneWidget,
      );
      expect(find.text('Add'), findsNothing);
      await tester.tap(find.text('Manage'));
      await tester.pumpAndSettle();
      expect(find.text('Promotions off'), findsOneWidget);
      expect(
        calls.every(
          (c) => [
            'whatsappGroupSettings',
            'whatsappGroupDiscovery',
          ].contains(c.method),
        ),
        isTrue,
      );
    },
  );

  testWidgets(
    'unsent retry needs confirmation and queues only its original group',
    (tester) async {
      var retries = 0;
      var queued = false;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings')
          return [
            {
              'id': 'failed',
              'name': 'Unsent trade group',
              'promote': true,
              'promotionsReady': true,
              'requestCanRetry': !queued,
              'requestStatus': queued ? 'PENDING' : 'COMPLETED',
              'requestEffectState': '',
              'requestDetail': 'Search unavailable; no send attempted',
            },
            {
              'id': 'unknown',
              'name': 'Held group',
              'promote': true,
              'requestCanRetry': false,
              'requestStatus': 'COMPLETED',
              'requestEffectState': 'UNCERTAIN',
            },
            {
              'id': 'done',
              'name': 'Delivered group',
              'promote': true,
              'requestCanRetry': false,
              'requestStatus': 'COMPLETED',
              'requestEffectState': 'VERIFIED',
            },
          ];
        if (call.method == 'retryUnsentWhatsAppGroupPromotion') {
          expect(call.arguments, {'id': 'failed'});
          retries++;
          queued = true;
          return true;
        }
        throw StateError(
          'Unexpected bulk request or permission write ${call.method}',
        );
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('Retry unsent request'));
      await tester.tap(find.text('Retry unsent request'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Cancel'));
      await tester.pumpAndSettle();
      expect(retries, 0);
      await tester.tap(find.text('Retry unsent request'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Retry request'));
      await tester.pumpAndSettle();
      expect(retries, 1);
      expect(find.text('Promotion queued'), findsOneWidget);
      expect(find.text('Delivery verified'), findsOneWidget);
      expect(find.text('Delivery unverified · do not resend'), findsOneWidget);
      expect(find.text('Retry unsent request'), findsNothing);
    },
  );

  testWidgets('group settings change only group automation', (tester) async {
    final writes = <MethodCall>[];
    var enabled = true;
    messenger.setMockMethodCallHandler(channel, (call) async {
      if (call.method == 'whatsappGroupSettings') return [];
      if (call.method == 'whatsappGroupsOverview')
        return {
          'groupsEnabled': enabled,
          'whatsAppEnabled': true,
          'ownerOn': true,
          'publishingPaused': false,
        };
      if (call.method == 'setAmaraSetting') {
        writes.add(call);
        enabled = call.arguments['value'] == true;
        return true;
      }
      throw StateError('Unexpected method ${call.method}');
    });
    addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
    await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Group automation'));
    await tester.pumpAndSettle();
    expect(writes.single.arguments, {
      'key': 'whatsAppGroupsEnabled',
      'value': false,
    });
    expect(enabled, isFalse);
  });

  testWidgets(
    'discovery and settings remain usable on a narrow phone with larger text',
    (tester) async {
      tester.view.physicalSize = const Size(360, 800);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.resetPhysicalSize);
      addTearDown(tester.view.resetDevicePixelRatio);
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings') return [];
        if (call.method == 'whatsappGroupDiscovery')
          return {
            'at': 1000,
            'fresh': true,
            'complete': true,
            'groups': [
              {
                'name':
                    'A very long complete WhatsApp trade group name for local community members',
                'state': 'new',
              },
            ],
          };
        if (call.method == 'whatsappGroupsOverview')
          return {
            'groupsEnabled': true,
            'whatsAppEnabled': false,
            'ownerOn': true,
          };
        throw StateError('Unexpected method ${call.method}');
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(
        MaterialApp(
          builder: (context, child) => MediaQuery(
            data: MediaQuery.of(
              context,
            ).copyWith(textScaler: const TextScaler.linear(1.3)),
            child: child!,
          ),
          home: const WhatsAppGroupsScreen(),
        ),
      );
      await tester.pumpAndSettle();
      await tester.tap(find.text('Discover'));
      await tester.pumpAndSettle();
      await tester.drag(find.byType(ListView), const Offset(0, -300));
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
      await tester.tap(find.text('Settings'));
      await tester.pumpAndSettle();
      expect(find.textContaining('Permitted group ads can still run'), findsOneWidget);
      expect(tester.takeException(), isNull);
    },
  );
  testWidgets(
    'ad contact is editable from group settings without changing permissions',
    (tester) async {
      var number = '+256700000001';
      final writes = <MethodCall>[];
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'whatsappGroupSettings') return [];
        if (call.method == 'whatsappGroupsOverview')
          return {
            'groupsEnabled': true,
            'whatsAppEnabled': true,
            'ownerOn': true,
            'publicAdWhatsApp': number,
          };
        if (call.method == 'setAmaraSetting') {
          expect(call.arguments['key'], 'publicAdWhatsApp');
          writes.add(call);
          number = call.arguments['value'] as String;
          return true;
        }
        throw StateError('Unexpected permission update ${call.method}');
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(const MaterialApp(home: WhatsAppGroupsScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Settings'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Public ad WhatsApp'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextFormField), '+256700000002');
      await tester.tap(find.text('Save'));
      await tester.pumpAndSettle();
      expect(writes.single.arguments, {
        'key': 'publicAdWhatsApp',
        'value': '+256700000002',
      });
      expect(find.text('+256700000002'), findsOneWidget);
    },
  );
}
