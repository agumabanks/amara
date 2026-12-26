import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';
import 'learning_investigation_screen.dart';

class LearningReviewScreen extends StatefulWidget {
  const LearningReviewScreen({super.key});
  @override State<LearningReviewScreen> createState()=>_LearningReviewScreenState();
}
class _LearningReviewScreenState extends State<LearningReviewScreen> {
  static const _kindNames={'WA_REPLY_INBOUND':'WhatsApp inquiries','WA_FOLLOWUP':'WhatsApp follow-ups',
    'WA_BROADCAST':'WhatsApp group posts','YOUTUBE_SHORT_PUBLISH':'YouTube Shorts',
    'TIKTOK_POST_PUBLISH':'TikTok posts','TIKTOK_STORY_PUBLISH':'TikTok stories','TIKTOK_COMMENT_REPLY':'TikTok comments',
    'INSTAGRAM_PUBLISH':'Instagram posts','INTERNAL_HEALTH_CHECK':'Phone health checks'};
  static const _failureNames={'TRANSIENT_NETWORK':'Network issue reported','UI_MISMATCH':'Screen controls did not match',
    'APP_STATE':'App state issue reported','PRECONDITION_GONE':'A required condition was missing','POLICY_BLOCKED':'Policy hold reported','UNKNOWN':'Unclassified issue reported'};
  late Future<Map<String,dynamic>> _status;
  bool _confirmed=false,_busy=false,_stopping=false;
  int _epoch=0;
  String? _error;
  @override void initState() { super.initState();_reload(); }
  void _reload() { _status=AgentChannel.learningReviewStatus().timeout(const Duration(seconds:10));_status.ignore(); }
  Future<void> _allow() async {
    if(_busy || !_confirmed)return;
    final epoch=++_epoch;
    setState(() { _busy=true;_error=null; });
    try {
      final status=await AgentChannel.allowReceiptLearning();
      if(status['businessVerified']!=true || status['enabled']!=true || status['automatic_changes']!=false)throw StateError('Unverified recording consent');
      if(mounted && epoch==_epoch)setState(()=>_status=Future.value(status));
    } catch(_) { if(mounted && epoch==_epoch)setState(()=>_error='Recording permission was not confirmed. Reopen the signed-in business and try again.'); }
    finally { if(mounted)setState(()=>_busy=false); }
  }
  Future<void> _stop() async {
    if(_stopping)return;
    ++_epoch;
    setState(() { _stopping=true;_confirmed=false;_error=null;
      _status=Future.value({'businessVerified':false,'reason':'Recording state is being checked. Do not assume it is off.'});
    });
    try {
      final ack=await AgentChannel.stopReceiptLearning();
      if(ack['stopped']!=true)throw StateError('Stop not verified');
      if(mounted)setState(()=>_status=Future.value({'businessVerified':false,'state':'STOPPED','reason':'Receipt observation recording stopped. Existing history is kept.'}));
    } catch(_) { if(mounted)setState(()=>_error='Stop could not be confirmed. Try again. Do not assume recording is off.'); }
    finally { if(mounted)setState(()=>_stopping=false); }
  }
  @override Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:const Text('Review recent work')),
    body:ListView(padding:const EdgeInsets.all(20),children:[
      const Text('What needs your review',style:TextStyle(fontSize:20,fontWeight:FontWeight.bold)),
      const Text('A blocked job may be correct. A verified receipt does not prove the answer was correct. No causes, reliability score or improvement are certified, and no rules change automatically.'),
      const SizedBox(height:16),
      FutureBuilder<Map<String,dynamic>>(future:_status,builder:(context,snapshot) {
        if(snapshot.hasError)return const Text('Recorded outcomes are unavailable, not zero. Stop remains available.');
        if(!snapshot.hasData)return const Text('Checking the signed-in business…');
        final status=snapshot.data!;
        if(status['businessVerified']!=true)return Text(status['reason']?.toString() ?? 'Current business could not be verified. Recording status is uncertain.');
        final report=status['report'] as Map?;
        return Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
          Text('Business: ${status['businessName']}'),
          Text(status['enabled']==true ? 'Receipt observations are recording locally.' : 'Not enabled for this business.'),
          if(status['otherScopeMayBeEnabled']==true)const Text('A previous business may still have recording enabled. Stop turns off all receipt observations.'),
          if(status['reviewUnavailable']==true)const Text('The review is unavailable; counts are unknown.'),
          if(report!=null) ...[
            Text('Last 7 days: ${report['recorded_work']} recorded work items. Observation coverage is UNKNOWN.'),
            for(final row in (report['by_kind'] as List? ?? []).cast<Map>())Padding(padding:const EdgeInsets.symmetric(vertical:8),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
              Text('${_kindNames[row['kind']] ?? 'Other recorded work'}: ${row['verified']} verified receipts · ${row['failed']} failed · ${row['uncertain']} uncertain · ${row['blocked']} blocked · ${row['unknown']} unknown'),
              if(row['reported_failure_codes'] is Map)for(final code in (row['reported_failure_codes'] as Map).entries)
                Text('${_failureNames[code.key] ?? 'Unclassified issue reported'}: ${code.value}. This is a report, not a verified cause.'),
            ])),
            const Text('These are recorded outcomes, not all eligible opportunities. No independent answer-quality reviews or proven causes are available.'),
          ],
          if(status['enabled']!=true) ...[
            CheckboxListTile(contentPadding:EdgeInsets.zero,value:_confirmed,onChanged:_busy || _stopping ? null : (v)=>setState(()=>_confirmed=v==true),
              title:const Text('Record local coded receipt outcomes, reported failure categories and retry attempts for this signed-in business for 7 days. No chat text, prompts, names or media. Stopping collection keeps history.')),
            FilledButton(onPressed:_busy || _stopping || !_confirmed ? null : _allow,child:const Text('Confirm recording with screen lock')),
          ],
        ]);
      }),
      const SizedBox(height:12),
      TextButton(onPressed:()=>Navigator.of(context).push(MaterialPageRoute<void>(builder:(_)=>const LearningInvestigationScreen())),child:const Text('Investigate recorded problems')),
      OutlinedButton(onPressed:_stopping ? null : _stop,child:Text(_stopping ? 'Stopping…' : 'Stop all receipt observations')),
      TextButton(onPressed:_busy || _stopping ? null : ()=>setState(_reload),child:const Text('Refresh review')),
      if(_error!=null)Text(_error!,style:TextStyle(color:Theme.of(context).colorScheme.error)),
    ]),
  );
}
