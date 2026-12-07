import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/work/meeting_commitments_screen.dart';

void main() {
  testWidgets(
    'load failure offers recovery and a declined cancellation keeps the reminder',
    (tester) async {
      const channel = MethodChannel('com.sanaa.agent/core');
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      var fetches = 0;
      var cancellations = 0;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'meetingCommitments') {
          if (++fetches == 1) throw PlatformException(code: 'unavailable');
          return [
            {
              'id': 'meeting-one',
              'subject': 'Demo meeting',
              'status': 'agreed',
            },
          ];
        }
        if (call.method == 'cancelMeetingCommitment') {
          expect(call.arguments, {'id': 'meeting-one'});
          cancellations++;
          return false;
        }
        throw MissingPluginException();
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
      await tester.pumpWidget(
        const MaterialApp(home: MeetingCommitmentsScreen()),
      );
      await tester.pumpAndSettle();
      expect(find.text('No meeting requests recorded'), findsNothing);
      await tester.tap(find.text('Try again'));
      await tester.pumpAndSettle();
      await tester.tap(find.byTooltip('Cancel commitment'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Keep'));
      await tester.pumpAndSettle();
      expect(cancellations, 0);
      await tester.tap(find.byTooltip('Cancel commitment'));
      await tester.pumpAndSettle();
      await tester.tap(find.widgetWithText(FilledButton, 'Cancel commitment'));
      await tester.pumpAndSettle();
      expect(cancellations, 1);
      expect(
        find.textContaining('Couldn’t confirm cancellation'),
        findsOneWidget,
      );
      expect(find.text('Demo meeting'), findsOneWidget);
    },
  );
}
