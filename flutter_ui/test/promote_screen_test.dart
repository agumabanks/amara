import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/promote/promote_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
  late List<MethodCall> calls;
  late bool offline;
  late String status;
  setUp(() {
    calls = [];
    offline = false;
    status = 'DRAFT';
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      switch (call.method) {
        case 'promoteCatalog':
          if (offline) {
            throw PlatformException(code: 'OFFLINE', message: 'No network');
          }
          return [
            {'id': '7', 'title': 'Office chair', 'imageAvailable': true},
            {'id': '8', 'title': 'Office desk', 'imageAvailable': true},
          ];
        case 'promoteTargets':
          return [
            {
              'id': 'a',
              'name': 'Market',
              'allowed': true,
              'ready': true,
              'intervalMinutes': 60,
            },
            {
              'id': 'b',
              'name': 'Offers',
              'allowed': true,
              'ready': true,
              'intervalMinutes': 60,
            },
          ];
        case 'promoteCampaigns':
          return [
            {
              'id': 'weekend',
              'name': 'Weekend',
              'revision': 2,
              'discountLabel': 'Back to school',
              'discountAmount': '10% off',
              'widgets': [
                {'type': 'WHATSAPP', 'value': 'WhatsApp: +256700000001'},
                {'type': 'LOCATION', 'value': 'Kampala'},
              ],
              'primaryListingId': '7',
              'targetAdCount': 3,
              'durationMillis': 86400000,
              'status': status,
              'targets': [
                {'targetId': 'a'},
              ],
              if (status != 'DRAFT')
                'deliveries': [
                  {
                    'index': 0,
                    'targetId': 'a',
                    'scheduledAtMillis': 1800000000000,
                    'outcome': 'VERIFIED',
                  },
                  {
                    'index': 1,
                    'targetId': 'b',
                    'scheduledAtMillis': 1800028800000,
                    'outcome': 'UNCERTAIN',
                  },
                  {
                    'index': 2,
                    'targetId': 'a',
                    'scheduledAtMillis': 1800057600000,
                    'outcome': 'PENDING',
                  },
                ],
              'held': 1,
              'pending': 2,
            },
          ];
        case 'setPromoteCampaignStatus':
          status = (call.arguments as Map)['status'] as String;
          return {'status': status};
        case 'previewPromoteDraft':
          final index = (call.arguments as Map)['index'] as int;
          return {
            'index': index,
            'image': base64Decode(
              'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR42mNgAAIAAAUAAen63NgAAAAASUVORK5CYII=',
            ),
            'caption': 'Office chair offer ${index + 1}',
            'targetId': 'a',
            'offsetMillis': index * 8 * 3600000,
          };
        case 'updatePromoteDraft':
          return {'id': 'weekend'};
        case 'createPromoteCampaign':
          return {'id': 'draft'};
        default:
          throw MissingPluginException(call.method);
      }
    });
  });
  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> show(WidgetTester tester, {bool active = true}) async {
    await tester.pumpWidget(MaterialApp(home: PromoteScreen(active: active)));
    await tester.pumpAndSettle();
  }

  Future<void> tap(WidgetTester tester, Finder finder) async {
    await tester.ensureVisible(finder);
    await tester.pumpAndSettle();
    await tester.tap(finder);
    await tester.pumpAndSettle();
  }

  testWidgets('inactive tab defers catalogue and activation requires review', (
    tester,
  ) async {
    await show(tester, active: false);
    expect(calls, isEmpty);
    await show(tester);
    expect(find.textContaining('starts on activation'), findsOneWidget);
    await tap(tester, find.text('Activate'));
    expect(find.textContaining('Office chair\nMarket'), findsOneWidget);
    await tap(tester, find.text('Review later'));
    expect(status, 'DRAFT');
    await tap(tester, find.text('Activate'));
    await tap(tester, find.widgetWithText(FilledButton, 'Activate').last);
    expect(status, 'ACTIVE');
  });

  testWidgets(
    'catalogue outage keeps pause and confirmed cancellation available',
    (tester) async {
      offline = true;
      status = 'ACTIVE';
      await show(tester);
      expect(find.text('Catalogue unavailable'), findsOneWidget);
      expect(find.text('Held  1'), findsOneWidget);
      await tap(tester, find.text('Pause'));
      expect(status, 'PAUSED');
      await tap(tester, find.byTooltip('Cancel campaign'));
      await tap(tester, find.text('Keep campaign'));
      expect(status, 'PAUSED');
      await tap(tester, find.byTooltip('Cancel campaign'));
      await tap(tester, find.text('Cancel campaign'));
      expect(status, 'CANCELLED');
      expect(calls.where((c) => c.method == 'promoteCatalog'), hasLength(1));
    },
  );

  testWidgets('draft cannot silently omit groups or supporting listings', (
    tester,
  ) async {
    await show(tester);
    await tap(tester, find.text('New campaign'));
    await tester.enterText(find.byType(TextFormField).first, 'Monday');
    await tap(tester, find.text('Market'));
    await tap(tester, find.text('Offers'));
    final save = find.text('Save draft');
    await tap(tester, save);
    expect(
      find.textContaining('at least one ad per selected group'),
      findsOneWidget,
    );
    await tap(tester, find.text('Offers'));
    await tap(tester, find.text('Office desk').last);
    await tap(tester, save);
    expect(find.textContaining('Increase the ad count'), findsOneWidget);
    expect(calls.where((c) => c.method == 'createPromoteCampaign'), isEmpty);
    await tester.enterText(find.byType(TextFormField).at(1), '25');
    await tester.pumpAndSettle();
    await tap(tester, save);
    expect(find.textContaining('Market requires'), findsOneWidget);
    expect(calls.where((c) => c.method == 'createPromoteCampaign'), isEmpty);
    await tester.enterText(find.byType(TextFormField).at(1), '4');
    await tester.pumpAndSettle();
    await tap(tester, save);
    final args =
        calls.singleWhere((c) => c.method == 'createPromoteCampaign').arguments
            as Map;
    expect(args['targetIds'], ['a']);
    expect(args['supportingListingIds'], ['8']);
    expect(args['targetAdCount'], 4);
    expect(args.containsKey('startsAtMillis'), isFalse);
    expect(status, 'DRAFT');
  });

  testWidgets('preview requests one draft slot at a time and never activates', (
    tester,
  ) async {
    await show(tester);
    await tap(tester, find.text('Preview ads'));
    Future<void> checkAd(String timing, String caption) async {
      expect(find.text(timing), findsOneWidget);
      final image = find.byType(Image);
      expect(image, findsOneWidget);
      await tester.drag(image, const Offset(0, -280));
      await tester.pumpAndSettle();
      expect(
        tester.widget<SelectableText>(find.byType(SelectableText)).data,
        caption,
      );
    }

    await checkAd('On activation', 'Office chair offer 1');
    await tap(tester, find.byTooltip('Next ad'));
    await checkAd('8h after activation', 'Office chair offer 2');
    await tap(tester, find.byTooltip('Close preview'));
    expect(
      calls
          .where((call) => call.method == 'previewPromoteDraft')
          .map((call) => call.arguments),
      [
        {'id': 'weekend', 'revision': 2, 'index': 0},
        {'id': 'weekend', 'revision': 2, 'index': 1},
      ],
    );
    expect(status, 'DRAFT');
    expect(
      calls.where((call) => call.method == 'setPromoteCampaignStatus'),
      isEmpty,
    );
  });

  testWidgets(
    'edit preserves form fields and sends the reviewed draft revision',
    (tester) async {
      await show(tester);
      await tap(tester, find.text('Edit draft'));
      expect(find.text('Back to school'), findsOneWidget);
      expect(find.text('+256700000001'), findsOneWidget);
      await tester.enterText(find.byType(TextFormField).first, 'Monday');
      await tester.pumpAndSettle();
      await tap(tester, find.text('Save changes'));
      final args =
          calls
                  .singleWhere((call) => call.method == 'updatePromoteDraft')
                  .arguments
              as Map;
      expect(args['revision'], 2);
      expect(args['id'], 'weekend');
      expect(args['name'], 'Monday');
      expect(args['discountAmount'], '10% off');
      expect(args['targetIds'], ['a']);
      expect(
        args['widgets'],
        contains(
          equals({'type': 'WHATSAPP', 'value': 'WhatsApp: +256700000001'}),
        ),
      );
      expect(status, 'DRAFT');
      expect(
        calls.where((call) => call.method == 'createPromoteCampaign'),
        isEmpty,
      );
    },
  );

  testWidgets('duplicate active campaign creates an independent draft', (
    tester,
  ) async {
    status = 'ACTIVE';
    await show(tester);
    expect(find.text('Edit draft'), findsNothing);
    await tap(tester, find.text('Duplicate'));
    expect(find.text('Copy of Weekend'), findsOneWidget);
    await tap(tester, find.text('Save draft'));
    final args =
        calls
                .singleWhere((call) => call.method == 'createPromoteCampaign')
                .arguments
            as Map;
    expect(args['name'], 'Copy of Weekend');
    expect(args['targetIds'], ['a']);
    for (final key in [
      'id',
      'revision',
      'status',
      'verified',
      'startsAtMillis',
    ]) {
      expect(args.containsKey(key), isFalse);
    }
    expect(status, 'ACTIVE');
  });

  testWidgets(
    'group report works offline and never treats uncertainty as delivery',
    (tester) async {
      offline = true;
      status = 'ACTIVE';
      await show(tester);
      await tap(tester, find.text('Delivery report'));
      expect(find.text('1 of 2 verified'), findsOneWidget);
      expect(find.text('0 of 1 verified'), findsOneWidget);
      await tap(tester, find.text('Offers'));
      expect(find.text('Ad 2 · Needs review'), findsOneWidget);
      await tap(tester, find.byTooltip('Close report'));
      expect(status, 'ACTIVE');
    },
  );
}
