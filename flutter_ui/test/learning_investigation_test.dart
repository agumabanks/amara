import 'dart:async';
import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/learning_investigation_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  testWidgets('opening reads history only and request needs separate opt in',(tester) async {
    final calls=<String>[];
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      calls.add(call.method);
      if(call.method=='proposeLearningInvestigation')return jsonEncode({'status':'UNREVIEWED_INVESTIGATION','automatic_changes':false,'cause_verified':false,'artifact_revision':1});
      return jsonEncode({'proposals':[]});
    });
    await tester.pumpWidget(const MaterialApp(home:LearningInvestigationScreen()));await tester.pumpAndSettle();
    expect(calls,['learningInvestigationHistory']);
    expect(tester.widget<FilledButton>(find.byType(FilledButton)).onPressed,isNull);
    await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Request once with screen lock'));await tester.tap(find.text('Request once with screen lock'));await tester.pumpAndSettle();
    expect(calls,['learningInvestigationHistory','proposeLearningInvestigation','learningInvestigationHistory']);
    expect(find.textContaining('Suggestion saved for human review'),findsOneWidget);
  });
  testWidgets('failed history is unavailable and never empty',(tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {throw PlatformException(code:'UNAVAILABLE');});
    await tester.pumpWidget(const MaterialApp(home:LearningInvestigationScreen()));await tester.pumpAndSettle();
    expect(find.textContaining('unavailable, not empty'),findsOneWidget);
    expect(find.textContaining('No saved suggestions'),findsNothing);
  });
  testWidgets('stop invalidates a late proposal without displaying success',(tester) async {
    final pending=Completer<String>();
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      if(call.method=='proposeLearningInvestigation')return pending.future;
      if(call.method=='stopReceiptLearning')return jsonEncode({'stopped':true});
      return jsonEncode({'proposals':[]});
    });
    await tester.pumpWidget(const MaterialApp(home:LearningInvestigationScreen()));await tester.pumpAndSettle();
    await tester.tap(find.byType(CheckboxListTile));await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Request once with screen lock'));await tester.tap(find.text('Request once with screen lock'));await tester.pump();
    await tester.ensureVisible(find.text('Stop recording and pending requests'));await tester.tap(find.text('Stop recording and pending requests'));await tester.pumpAndSettle();
    pending.complete(jsonEncode({'status':'UNREVIEWED_INVESTIGATION','automatic_changes':false,'cause_verified':false,'artifact_revision':1}));await tester.pumpAndSettle();
    expect(find.textContaining('Recording stopped.'),findsOneWidget);expect(find.textContaining('Suggestion saved'),findsNothing);
  });
  testWidgets('inactive saved suggestion remains visibly unreviewed',(tester) async {
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async=>jsonEncode({'proposals':[{'current_context':false,'hypotheses':[{'proposed_check':'OWNER_POLICY_REVIEW'}]}]}));
    await tester.pumpWidget(const MaterialApp(home:LearningInvestigationScreen()));await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Owner must review the policy hold'),200);await tester.pumpAndSettle();
    expect(find.textContaining('Old or inactive context'),findsOneWidget);
    expect(find.textContaining('not a proven cause'),findsWidgets);
  });
}
