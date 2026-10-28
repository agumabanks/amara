import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';

/// Suggestions for human investigation only. Opening this screen never calls a model.
class LearningInvestigationScreen extends StatefulWidget {
  const LearningInvestigationScreen({super.key});
  @override State<LearningInvestigationScreen> createState()=>_LearningInvestigationScreenState();
}
class _LearningInvestigationScreenState extends State<LearningInvestigationScreen> {
  static const _checks={'REVIEW_UI_FIXTURE':'Review the screen evidence',
    'CHECK_NETWORK_TRACE':'Check connection evidence','REVIEW_APP_STATE':'Review the app state',
    'REVIEW_TASK_REQUIREMENTS':'Review the task requirements','OWNER_POLICY_REVIEW':'Owner must review the policy hold',
    'INDEPENDENT_REVIEW':'Ask for an independent review'};
  bool _confirmed=false,_busy=false,_stopping=false;
  int _epoch=0;
  String? _message;
  late Future<Map<String,dynamic>> _history;
  @override void initState() { super.initState();_refresh(); }
  void _refresh() { _history=AgentChannel.learningInvestigationHistory().timeout(const Duration(seconds:10));_history.ignore(); }
  Future<void> _request() async {
    if(!_confirmed || _busy || _stopping)return;
    final epoch=++_epoch;
    setState(() { _busy=true;_message=null; });
    try {
      final result=await AgentChannel.proposeLearningInvestigation();
      if(result['status']!='UNREVIEWED_INVESTIGATION' || result['automatic_changes']!=false || result['cause_verified']!=false || result['artifact_revision'] is! num)throw StateError('Unconfirmed proposal');
      if(mounted && epoch==_epoch)setState(() { _message='Suggestion saved for human review. No rules or actions changed.';_confirmed=false;_refresh(); });
    } catch(_) { if(mounted && epoch==_epoch)setState(()=>_message='A suggestion was not confirmed. Check recording permission, the signed-in business and model setup. No automatic retry.'); }
    finally { if(mounted)setState(()=>_busy=false); }
  }
  Future<void> _stop() async {
    if(_stopping)return;
    ++_epoch;
    setState(() { _stopping=true;_confirmed=false;_message=null; });
    try {
      final ack=await AgentChannel.stopReceiptLearning();
      if(ack['stopped']!=true)throw StateError('Unconfirmed stop');
      if(mounted)setState(() { _message='Recording stopped. Pending suggestions cannot be confirmed. Already sent data cannot be recalled; saved history is kept.';_refresh(); });
    } catch(_) { if(mounted)setState(()=>_message='Stop could not be confirmed. Try again. Do not assume recording is off.'); }
    finally { if(mounted)setState(()=>_stopping=false); }
  }
  @override Widget build(BuildContext context)=>Scaffold(appBar:AppBar(title:const Text('Investigate recorded problems')),
    body:ListView(padding:const EdgeInsets.all(20),children:[
      const Text('Suggestions need human review',style:TextStyle(fontSize:20,fontWeight:FontWeight.bold)),
      const Text('Amara can suggest what to check. A suggestion is not a proven cause, a fix or permission to act. Policy holds stay in place.'),
      CheckboxListTile(contentPadding:EdgeInsets.zero,value:_confirmed,onChanged:_busy || _stopping ? null : (v)=>setState(()=>_confirmed=v==true),
        title:const Text('Send one sample of up to 10 coded recorded problems to the configured Groq model at api.groq.com. Includes evidence references, task types, outcomes, times, build numbers and reported failure codes. No chat text, names, phone numbers or media. Recording consent must be active.')),
      FilledButton(onPressed:_confirmed && !_busy && !_stopping ? _request : null,child:Text(_busy ? 'Waiting for review suggestion…' : 'Request once with screen lock')),
      OutlinedButton(onPressed:_stopping ? null : _stop,child:const Text('Stop recording and pending requests')),
      if(_message!=null)Padding(padding:const EdgeInsets.symmetric(vertical:12),child:Text(_message!)),
      const Divider(),const Text('Saved suggestions — unreviewed'),
      FutureBuilder<Map<String,dynamic>>(future:_history,builder:(context,snapshot) {
        if(snapshot.hasError)return const Text('Saved suggestions are unavailable, not empty. Existing history is kept.');
        if(!snapshot.hasData)return const Text('Checking saved suggestions…');
        final rows=snapshot.data!['proposals'];
        if(rows is! List)return const Text('Saved suggestions could not be verified.');
        if(rows.isEmpty)return const Text('No saved suggestions for this verified business.');
        return Column(crossAxisAlignment:CrossAxisAlignment.start,children:[for(final row in rows.whereType<Map>())Card(child:Padding(
          padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
            const Text('Unreviewed suggestion — not a proven cause'),
            if(row['current_context']!=true)const Text('Old or inactive context. Do not use this as current guidance.'),
            for(final group in (row['hypotheses'] as List? ?? []).whereType<Map>())
              Text(_checks[group['proposed_check']] ?? 'Suggestion could not be verified'),
            const Text('Independent evidence and evaluation are still required. No automatic changes.'),
          ])))]);
      }),
      TextButton(onPressed:_busy || _stopping ? null : ()=>setState(_refresh),child:const Text('Refresh saved suggestions')),
    ]));
}
