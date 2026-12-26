import 'package:flutter/material.dart';
import '../../bridge/agent_channel.dart';
import 'business_draft_practice_panel.dart';

class BusinessMarketingScreen extends StatefulWidget {
  const BusinessMarketingScreen({super.key,required this.businessId,required this.revision,required this.businessName});
  final String businessId,businessName;
  final int revision;
  @override
  State<BusinessMarketingScreen> createState()=>_BusinessMarketingScreenState();
}
class _BusinessMarketingScreenState extends State<BusinessMarketingScreen> {
  Map<String,dynamic>? _status,_draft;
  late Future<List<Map<String,dynamic>>> _history;
  String? _error;
  String _channel='LINKEDIN',_language='ENGLISH';
  bool _busy=false,_revoking=false,_confirmed=false;
  int _readEpoch=0,_operationEpoch=0;
  @override void initState() { super.initState();_loadHistory();_refresh(); }
  void _loadHistory() {
    _history=AgentChannel.businessMarketingDraftHistory(widget.businessId,widget.revision);
    _history.ignore();
  }
  Future<void> _refresh() async {
    final epoch=++_readEpoch;
    try {
      final status=await AgentChannel.businessMarketingStatus(widget.businessId,widget.revision);
      if(mounted && epoch==_readEpoch)setState(()=>_status=status);
    } catch(_) {
      if(mounted && epoch==_readEpoch)setState(()=>_error='Could not check drafting consent. No request was started.');
    }
  }
  Future<void> _allow() async {
    if(_busy || !_confirmed)return;
    final epoch=++_operationEpoch;
    setState(() { _busy=true;_error=null; });
    try {
      final status=await AgentChannel.allowBusinessMarketingDrafts(widget.businessId,widget.revision,7);
      if(mounted && epoch==_operationEpoch) { ++_readEpoch;setState(()=>_status=status); }
    } catch(_) {
      if(mounted && epoch==_operationEpoch)setState(()=>_error='Consent was not confirmed. No draft was requested.');
    } finally { if(mounted)setState(()=>_busy=false); }
  }
  Future<void> _revoke() async {
    if(_revoking)return;
    ++_operationEpoch;++_readEpoch;
    setState(() { _revoking=true;_draft=null;_status=null;_error=null;_confirmed=false; });
    try {
      await AgentChannel.revokeBusinessMarketingDrafts(widget.businessId);
      await _refresh();
      if(mounted)ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('Future draft requests blocked. Already transmitted data cannot be recalled.')));
    } catch(_) {
      if(mounted)setState(()=>_error='Revocation was not confirmed. Turn Amara off and check consent before continuing.');
    } finally { if(mounted)setState(()=>_revoking=false); }
  }
  Future<void> _generate() async {
    if(_busy || _revoking || _status?['consentEnabled']!=true)return;
    final epoch=++_operationEpoch;
    setState(() { _busy=true;_draft=null;_error=null; });
    try {
      final draft=await AgentChannel.generateBusinessMarketingDraft(widget.businessId,widget.revision,_channel,_language);
      if(draft['business_id']!=widget.businessId || draft['profile_revision']!=widget.revision ||
        draft['status']!='UNREVIEWED_DRAFT' || draft['external_actions_authorized']!=false)throw StateError('Draft scope was not verified');
      if(mounted && epoch==_operationEpoch)setState(() { _draft=draft;_loadHistory(); });
    } catch(_) {
      if(mounted && epoch==_operationEpoch)setState(()=>_error='Draft could not be verified and saved. Check facts, consent, model access and Amara power. Nothing was posted or sent to a customer.');
    } finally { if(mounted)setState(()=>_busy=false); }
  }
  @override Widget build(BuildContext context)=>Scaffold(
    appBar:AppBar(title:const Text('Marketing drafts')),
    body:ListView(padding:const EdgeInsets.all(20),children:[
      Text(widget.businessName,style:Theme.of(context).textTheme.titleLarge),
      const Text('Drafts only. No accounts are connected here. Nothing is posted or sent to a customer. Paid ads are unavailable.'),
      const SizedBox(height:16),
      if(_status==null && _error==null)const Text('Checking current public facts and consent…'),
      if(_status?['status']=='UNAVAILABLE')Text(_status?['reason']?.toString() ?? 'Review current public business facts first.'),
      TextButton(onPressed:_busy ? null : _refresh,child:const Text('Check facts and consent again')),
      if(_status?['status']=='PUBLIC_MARKETING_DRAFTS_ONLY') ...[
        Text('External processor: ${_status!['processor']} · Model: ${_status!['model']}'),
        const Text('Only reviewed public business facts are sent. Private chats, screenshots and customer files are excluded. Revocation stops future requests; data already sent cannot be recalled. Your provider usage limits or charges may apply.'),
        if(_status?['consentEnabled']!=true) ...[
          CheckboxListTile(contentPadding:EdgeInsets.zero,value:_confirmed,onChanged:_busy ? null : (value)=>setState(()=>_confirmed=value==true),
            title:const Text('Allow these public facts to be processed for marketing drafts for 7 days.')),
          OutlinedButton(onPressed:_busy || !_confirmed ? null : _allow,child:const Text('Confirm consent with screen lock')),
        ] else const Text('Public-data drafting consent is active for this exact saved profile and model.'),
      ],
      // Available even while a model request or consent check is pending.
      TextButton(onPressed:_revoking ? null : _revoke,child:Text(_revoking ? 'Revoking…' : 'Stop future model draft requests')),
      const SizedBox(height:20),
      DropdownButtonFormField<String>(initialValue:_channel,decoration:const InputDecoration(labelText:'Organic channel'),
        items:[for(final entry in const {'LINKEDIN':'LinkedIn','INSTAGRAM':'Instagram','TIKTOK':'TikTok','YOUTUBE':'YouTube','X':'X'}.entries)
          DropdownMenuItem(value:entry.key,child:Text(entry.value))],onChanged:_busy ? null : (value)=>setState(()=>_channel=value!)),
      const SizedBox(height:16),
      DropdownButtonFormField<String>(initialValue:_language,decoration:const InputDecoration(labelText:'Draft language · human review required'),
        items:const [DropdownMenuItem(value:'ENGLISH',child:Text('English · not certified')),DropdownMenuItem(value:'FRENCH',child:Text('French · experimental'))],
        onChanged:_busy ? null : (value)=>setState(()=>_language=value!)),
      const SizedBox(height:20),
      FilledButton(onPressed:_busy || _revoking || _status?['consentEnabled']!=true ? null : _generate,
        child:Text(_busy ? 'Working…' : 'Generate draft with Groq')),
      if(_error!=null)Text(_error!,style:TextStyle(color:Theme.of(context).colorScheme.error)),
      BusinessDraftPracticePanel(businessId:widget.businessId,revision:widget.revision),
      const SizedBox(height:20),
      FutureBuilder<List<Map<String,dynamic>>>(future:_history,builder:(context,snapshot) {
        if(snapshot.hasError)return const Text('Saved draft history could not be verified. Existing records are kept.');
        if(!snapshot.hasData)return const Text('Opening saved draft history…');
        return ExpansionTile(title:const Text('Saved drafts · always need human review'),children:[
          if(snapshot.data!.isEmpty)const ListTile(title:Text('No saved drafts yet.')),
          for(final draft in snapshot.data!)ListTile(
            title:Text(draft['title'].toString()),
            subtitle:Text('${draft['current_facts']==true ? 'Facts match the current review' : 'Facts changed or expired — do not reuse without review'}\n${draft['body']}\nUnreviewed ${draft['channel']} / ${draft['language']} draft. No publishing permission.'),
          ),
        ]);
      }),
      if(_draft!=null) ...[
        const SizedBox(height:20),
        if(_draft!['practice_diagnostics']=='UNAVAILABLE')const Text('Practice diagnostics were not fully recorded. No reliability score is available.'),
        const Text('UNREVIEWED DRAFT · accuracy and language are not verified',style:TextStyle(fontWeight:FontWeight.bold)),
        Text(_draft!['title'].toString(),style:Theme.of(context).textTheme.titleMedium),
        Text(_draft!['body'].toString()),
        Text('Source fields: ${(_draft!['source_fields'] as List).join(', ')}'),
        for(final uncertainty in (_draft!['uncertainties'] as List))Text('Needs review: $uncertainty'),
        const Text('Check every claim before using this copy. This screen has no publishing or sending control.'),
      ],
    ]),
  );
}
