package co.sanaa.agent.workflows

import co.sanaa.agent.core.work.WorkContract
import org.json.JSONArray
import org.json.JSONObject

/** Exact execution inputs/definition binding; digest is not business or recipient authority. */
internal object WorkflowExecutionBinding {
    fun contractSnapshot(c:WorkContract)=c.copy(deliverables=c.deliverables.toList(),successCriteria=c.successCriteria.toList(),
        dependencies=c.dependencies.toList(),allowedSystems=c.allowedSystems.toSet(),
        approvalPolicy=c.approvalPolicy.copy(requireFreshApprovalFor=c.approvalPolicy.requireFreshApprovalFor.toSet()),
        verificationRules=c.verificationRules.toList(),escalationConditions=c.escalationConditions.toList(),followUpObligations=c.followUpObligations.toList())
    fun workflowSnapshot(w:DepartmentWorkflow)=w.copy(inputContract=w.inputContract.toSet(),
        executionGraph=w.executionGraph.map { it.copy(after=it.after.toList()) },requiredReportSections=w.requiredReportSections.toList(),
        consequentialActions=w.consequentialActions.toSet(),escalationConditions=w.escalationConditions.toList())
    fun fingerprint(w:DepartmentWorkflow,c:WorkContract,inputs:Map<String,String>):String {
        val steps=JSONArray()
        w.executionGraph.forEach { step -> steps.put(JSONArray().put(step.id).put(step.kind.name)
            .put(step.capability ?: JSONObject.NULL).put(JSONArray(step.after)).put(step.producesSection ?: JSONObject.NULL)) }
        val orderedInputs=JSONArray();inputs.toSortedMap().forEach { (key,value) -> orderedInputs.put(JSONArray().put(key).put(value)) }
        val framed=JSONArray().put("amara-workflow-execution-v1").put(c.fingerprint()).put(w.id).put(w.name)
            .put(JSONArray(w.inputContract.sorted())).put(w.dataClassification.name).put(steps).put(JSONArray(w.requiredReportSections))
            .put(JSONArray(w.consequentialActions.sorted())).put(JSONArray(w.escalationConditions)).put(orderedInputs).toString()
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(framed.toByteArray(Charsets.UTF_8))
        val digits="0123456789abcdef"
        return buildString(64) { digest.forEach { byte -> val value=byte.toInt() and 255;append(digits[value ushr 4]);append(digits[value and 15]) } }
    }
}
