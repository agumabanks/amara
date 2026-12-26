import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/business_setup_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.sanaa.agent/core');
  tearDown(
    () => TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null),
  );

  testWidgets(
    'business screen appears while storage is loading and retries read errors',
    (tester) async {
      var fail = true;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'businessChannelInventory')
              return <Map<String, dynamic>>[];
            if (fail) throw PlatformException(code: 'PROFILE_UNAVAILABLE');
            return '[]';
          });
      await tester.pumpWidget(const MaterialApp(home: BusinessSetupScreen()));
      expect(find.text('Your businesses'), findsOneWidget);
      await tester.pumpAndSettle();
      expect(find.text('Try again'), findsOneWidget);
      fail = false;
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();
      expect(find.textContaining('does not connect accounts'), findsOneWidget);
      expect(find.textContaining('No business saved yet'), findsOneWidget);
    },
  );

  testWidgets('installed channel is shown without account or ads authority', (
    tester,
  ) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'businessChannelInventory')
            return [
              {
                'channel': 'LinkedIn',
                'presence': 'INSTALLED',
                'observedAt': 1000,
              },
              {'channel': 'X', 'presence': 'UNKNOWN', 'observedAt': 1000},
            ];
          return '[]';
        });
    await tester.pumpWidget(const MaterialApp(home: BusinessSetupScreen()));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Channel apps on this phone'));
    await tester.pumpAndSettle();
    expect(find.text('LinkedIn'), findsOneWidget);
    expect(find.text('App found · account not checked'), findsOneWidget);
    expect(find.text('Could not check this app'), findsOneWidget);
    expect(find.textContaining('Paid ads are unavailable'), findsOneWidget);
  });

  testWidgets(
    'owner import shows the signed-in business as an incomplete draft',
    (tester) async {
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            if (call.method == 'businessChannelInventory')
              return <Map<String, dynamic>>[];
            if (call.method == 'importTerminalBusinessProfile')
              return jsonEncode({
                'business_id': '00000000-0000-4000-8000-000000000001',
                'revision': 1,
                'public_name': 'Signed Shop',
                'category': '',
                'timezone': '',
                'currency': '',
                'state': 'DRAFT',
              });
            return '[]';
          });
      await tester.pumpWidget(const MaterialApp(home: BusinessSetupScreen()));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Use business signed into Soko Terminal'));
      await tester.pumpAndSettle();
      expect(find.text('Signed Shop'), findsOneWidget);
      expect(
        find.textContaining('does not give Amara permission'),
        findsOneWidget,
      );
      final fields = tester
          .widgetList<TextFormField>(find.byType(TextFormField))
          .toList();
      expect(fields[1].controller!.text, isEmpty);
      expect(fields[3].controller!.text, isEmpty);
      expect(fields[4].controller!.text, isEmpty);
    },
  );

  testWidgets('failed save keeps entries and stable identity for safe retry', (
    tester,
  ) async {
    final saved = <Map<String, dynamic>>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          final args = Map<String, dynamic>.from(call.arguments as Map);
          saved.add(
            Map<String, dynamic>.from(
              jsonDecode(args['profile'] as String) as Map,
            ),
          );
          throw PlatformException(code: 'PROFILE_UNAVAILABLE');
        });
    await tester.pumpWidget(
      const MaterialApp(home: BusinessProfileEditor(profile: {})),
    );
    final fields = find.byType(TextFormField);
    await tester.enterText(fields.at(0), 'Village Repairs');
    await tester.enterText(fields.at(1), 'Bicycle workshop');
    await tester.scrollUntilVisible(
      find.text('Save business draft'),
      500,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Save business draft'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Your entries are still here'), findsOneWidget);
    expect(saved.single['public_name'], 'Village Repairs');
    await tester.scrollUntilVisible(
      find.text('Save business draft'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Save business draft'));
    await tester.pumpAndSettle();
    expect(saved.length, 2);
    expect(saved[0]['business_id'], saved[1]['business_id']);
  });

  testWidgets(
    'owner deletion uses exact profile revision and reports cleanup uncertainty',
    (tester) async {
      Map<dynamic, dynamic>? requested;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            expect(call.method, 'deleteBusinessProfile');
            requested = call.arguments as Map;
            return {'deleted': true, 'keyCleanupConfirmed': false};
          });
      await tester.pumpWidget(
        MaterialApp(
          home: Builder(
            builder: (context) => Scaffold(
              body: TextButton(
                child: const Text('Open saved'),
                onPressed: () => Navigator.push(
                  context,
                  MaterialPageRoute<void>(
                    builder: (_) => const BusinessProfileEditor(
                      profile: {
                        'business_id': '00000000-0000-4000-8000-000000000001',
                        'revision': 7,
                        'public_name': 'Shop',
                        'category': 'Retail',
                      },
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      );
      await tester.tap(find.text('Open saved'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(
        find.text('Delete saved draft'),
        500,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Delete saved draft'));
      await tester.pumpAndSettle();
      expect(requested, isNull);
      await tester.tap(find.text('Delete draft'));
      await tester.pumpAndSettle();
      expect(requested!['businessId'], '00000000-0000-4000-8000-000000000001');
      expect(requested!['revision'], 7);
      expect(find.text('Open saved'), findsOneWidget);
      expect(
        find.textContaining('cleanup could not be confirmed'),
        findsOneWidget,
      );
    },
  );

  testWidgets('only acknowledged saves close the editor', (tester) async {
    final done = Completer<String>();
    var calls = 0;
    Map<String, dynamic>? submitted;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          calls++;
          submitted = Map<String, dynamic>.from(
            jsonDecode((call.arguments as Map)['profile'] as String) as Map,
          );
          return done.future;
        });
    await tester.pumpWidget(
      MaterialApp(
        home: Builder(
          builder: (context) => Scaffold(
            body: TextButton(
              child: const Text('Open'),
              onPressed: () => Navigator.push(
                context,
                MaterialPageRoute<void>(
                  builder: (_) => const BusinessProfileEditor(
                    profile: {'public_name': 'Shop', 'category': 'Retail'},
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Save business draft'),
      500,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Save business draft'));
    await tester.pump();
    expect(find.text('Saving…'), findsOneWidget);
    expect(calls, 1);
    done.complete(jsonEncode({...submitted!, 'revision': 1}));
    await tester.pumpAndSettle();
    expect(find.text('Open'), findsOneWidget);
    expect(find.text('Business draft saved'), findsOneWidget);
  });
  testWidgets(
    'cancelled review retains saved revision for retry and requires public confirmation',
    (tester) async {
      final revisions = <int>[];
      var reviews = 0;
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
          .setMockMethodCallHandler(channel, (call) async {
            final args = Map<String, dynamic>.from(call.arguments as Map);
            if (call.method == 'saveBusinessProfile') {
              final data = Map<String, dynamic>.from(
                jsonDecode(args['profile'] as String) as Map,
              );
              revisions.add(args['expectedRevision'] as int);
              return jsonEncode({
                ...data,
                'revision': (data['revision'] as int) + 1,
              });
            }
            expect(call.method, 'reviewBusinessFacts');
            reviews++;
            expect(args['revision'], reviews);
            expect(args['validDays'], 30);
            throw PlatformException(code: 'OWNER_AUTH_CANCELLED');
          });
      await tester.pumpWidget(
        const MaterialApp(
          home: BusinessProfileEditor(
            profile: {'public_name': 'Shop', 'category': 'Retail'},
          ),
        ),
      );
      await tester.scrollUntilVisible(
        find.text('Save and approve for drafting'),
        500,
        scrollable: find.byType(Scrollable).first,
      );
      expect(
        tester
            .widget<OutlinedButton>(
              find.widgetWithText(
                OutlinedButton,
                'Save and approve for drafting',
              ),
            )
            .onPressed,
        isNull,
      );
      await tester.tap(find.widgetWithText(CheckboxListTile, 'I checked these public business details and they are correct.'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Save and approve for drafting'));
      await tester.pumpAndSettle();
      expect(
        find.textContaining('Draft saved. Fact review was not confirmed'),
        findsOneWidget,
      );
      await tester.scrollUntilVisible(
        find.text('Save and approve for drafting'),
        200,
        scrollable: find.byType(Scrollable).first,
      );
      await tester.tap(find.text('Save and approve for drafting'));
      await tester.pumpAndSettle();
      expect(revisions, [0, 1]);
      expect(reviews, 2);
      expect(find.text('Business information'), findsOneWidget);
    },
  );
}
