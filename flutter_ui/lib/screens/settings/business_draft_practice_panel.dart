import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';

class BusinessDraftPracticePanel extends StatefulWidget {
  const BusinessDraftPracticePanel({super.key,required this.businessId,required this.revision});
  final String businessId;
  final int revision;
  @override State<BusinessDraftPracticePanel> createState()=>_BusinessDraftPracticePanelState();
}
class _BusinessDraftPracticePanelState extends State<BusinessDraftPracticePanel> {
  late Future<Map<String,dynamic>> _status;
  bool _confirmed=false,_busy=false,_revoking=false;
  String? _error;
  int _epoch=0;
  @override void initState() { super.initState();_reload(); }
  void _reload() {
    _status=AgentChannel.businessDraftPracticeStatus(widget.businessId,widget.revision);
    _status.ignore();
  }
  Future<void> _allow() async {
    if(_busy || !_confirmed)return;
    final epoch=++_epoch;
    setState(() { _busy=true;_error=null; });
    try {
      final status=await AgentChannel.allowBusinessDraftPractice(widget.businessId,widget.revision);
      if(mounted && epoch==_epoch)setState(()=>_status=Future.value(status));
    } catch(_) { if(mounted && epoch==_epoch)setState(()=>_error='Recording consent was not confirmed.'); }
    finally { if(mounted)setState(()=>_busy=false); }
  }
  Future<void> _revoke() async {
    if(_revoking)return;
    ++_epoch;
    setState(() { _revoking=true;_error=null;_confirmed=false; });
    try {
      await AgentChannel.revokeBusinessDraftPractice(widget.businessId);
      if(mounted)setState(_reload);
    } catch(_) { if(mounted)setState(()=>_error='Recording stop was not confirmed. Try again.'); }
    finally { if(mounted)setState(()=>_revoking=false); }
  }
  @override Widget build(BuildContext context)=>ExpansionTile(
    title:const Text('Local practice diagnostics'),
    subtitle:const Text('Optional. Practice data is excluded from real-pilot scores.'),
    children:[Padding(padding:const EdgeInsets.all(12),child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
      const Text('Only local request times, coded blockers and saved-artifact references are recorded. No prompts, names, chats or draft copy in these counters. Stopping collection keeps existing history.'),
      FutureBuilder<Map<String,dynamic>>(future:_status,builder:(context,snapshot) {
        if(snapshot.hasError)return const Text('Practice counters are unavailable, not zero.');
        if(!snapshot.hasData)return const Text('Checking local recording consent…');
        final status=snapshot.data!;final report=status['report'] as Map?;
        return Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
          Text(status['recording_status']=='UNAVAILABLE' ? 'Recording is UNCERTAIN; counts may be incomplete.' : status['enabled']==true ? 'Local practice recording is on.' : 'Recording is off. No new request measurements will be collected.'),
          if(status['enabled']!=true) ...[
            CheckboxListTile(contentPadding:EdgeInsets.zero,value:_confirmed,onChanged:_busy || _revoking ? null : (v)=>setState(()=>_confirmed=v==true),
              title:const Text('Record local practice draft requests for this saved profile for 7 days.')),
            OutlinedButton(onPressed:_busy || _revoking || !_confirmed ? null : _allow,child:const Text('Confirm practice recording with screen lock')),
          ],
          if(report!=null) ...[
            Text('Last 7 days: ${report['requests']} requests · ${report['blocked']} blocked · ${report['failed']} not returned'),
            Text('${report['model_attempted']} model attempts · ${report['draft_stored']} unreviewed drafts stored · ${report['pending']} pending'),
            if(report['blocker_reasons'] is Map)for(final reason in (report['blocker_reasons'] as Map).entries)Text('${reason.key}: ${reason.value}'),
            const Text('Stages can overlap. Saved copy is not verified delivery or correctness. No production reliability score or independent quality review is available.'),
            const Text('Counts can change if records arrive late.'),
          ],
        ]);
      }),
      TextButton(onPressed:_revoking ? null : _revoke,child:Text(_revoking ? 'Stopping recording…' : 'Stop future practice recording')),
      TextButton(onPressed:_busy || _revoking ? null : ()=>setState(_reload),child:const Text('Refresh practice counts')),
      if(_error!=null)Text(_error!,style:TextStyle(color:Theme.of(context).colorScheme.error)),
    ]))],
  );
}
