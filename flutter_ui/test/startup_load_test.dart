import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sanaa_agent_ui/main.dart';
import 'package:sanaa_agent_ui/screens/chat/chat_screen.dart';
import 'package:sanaa_agent_ui/screens/market/market_screen.dart';
void main() {
 TestWidgetsFlutterBinding.ensureInitialized();
 testWidgets('Home starts without constructing or polling hidden tabs', (tester) async {
  final calls=<MethodCall>[];
  TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger.setMockMethodCallHandler(const MethodChannel('com.sanaa.agent/core'),(call) async {
   calls.add(call);
   if(call.method=='autonomousDashboard')return {'loop':{'ownerOn':true},'queue':{'dueCount':0}};
   return <String,dynamic>{};
  });
  tester.binding.handleAppLifecycleStateChanged(AppLifecycleState.resumed);
  await tester.pumpWidget(MaterialApp(theme:ThemeData.dark(),home:const AppShell()));
  await tester.pump(const Duration(milliseconds:150));
  expect(find.byType(ChatScreen,skipOffstage:false),findsNothing);
  expect(find.byType(MarketScreen,skipOffstage:false),findsNothing);
  expect(calls.where((x)=>x.method=='chatHistory'),isEmpty);
  expect(calls.where((x)=>x.method=='marketDashboard').every((x)=>(x.arguments as Map)['summaryOnly']==true),isTrue);
  expect(tester.takeException(),isNull);
  await tester.pumpWidget(const SizedBox());
 });
}
