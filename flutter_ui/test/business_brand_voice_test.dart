import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/screens/settings/business_setup_screen.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel=MethodChannel('com.sanaa.agent/core');
  tearDown(()=>TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,null));
  testWidgets('public style is editable in draft payload with private-data warning',(tester) async {
    Map? saved;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(channel,(call) async {
      final args=Map.from(call.arguments as Map);saved=jsonDecode(args['profile'] as String) as Map;
      throw PlatformException(code:'SAVE_UNAVAILABLE');
    });
    await tester.pumpWidget(const MaterialApp(home:BusinessProfileEditor(profile:{
      'business_id':'00000000-0000-4000-8000-000000000001','revision':1,'public_name':'Village workshop','category':'Repairs',
      'timezone':'Africa/Kampala','currency':'UGX','brand_voice':'Clear and welcoming',
    })));
    await tester.pumpAndSettle();
    final field=find.ancestor(of:find.text('How should your public posts sound?'),matching:find.byType(TextFormField));
    await tester.scrollUntilVisible(field,300,scrollable:find.byType(Scrollable).first);await tester.pumpAndSettle();
    expect(tester.widget<TextFormField>(field).controller!.text,'Clear and welcoming');
    expect(find.textContaining('no customer details or private examples'),findsOneWidget);
    await tester.enterText(field,'Professional, friendly, simple words');
    await tester.scrollUntilVisible(find.text('Save business draft'),300,scrollable:find.byType(Scrollable).first);await tester.pumpAndSettle();
    await tester.tap(find.text('Save business draft'));await tester.pumpAndSettle();
    expect(saved!['brand_voice'],'Professional, friendly, simple words');expect(saved!['business_id'],'00000000-0000-4000-8000-000000000001');
    expect(find.textContaining('Your entries are still here'),findsOneWidget);
  });
}
