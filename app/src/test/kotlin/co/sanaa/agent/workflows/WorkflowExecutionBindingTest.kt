package co.sanaa.agent.workflows

import co.sanaa.agent.core.work.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WorkflowExecutionBindingTest {
    private fun workflow()=DepartmentWorkflow("flow","Flow",setOf("target","content"),DataClassification.CUSTOMER_DATA,
        listOf(GraphStep("one",DepartmentWorkflow.StepKind.OBSERVE,null,producesSection="Evidence"),
            GraphStep("two",DepartmentWorkflow.StepKind.DRAFT,null,listOf("one"),"Draft")),listOf("Evidence","Draft"),setOf("send"),listOf("unknown"))
    private fun contract()=WorkContract("id","objective","owner",listOf("report"),listOf("correct"),null,emptyList(),setOf("device"),
        DataClassification.CUSTOMER_DATA,null,ApprovalPolicy(),listOf("verify"),emptyList(),emptyList(),1000)
    private val inputs=mapOf("target" to "synthetic-target","content" to "synthetic-content")
    @Test fun allDefinitionAndGraphFieldsAreBound() {
        val w=workflow();val c=contract();val baseline=WorkflowExecutionBinding.fingerprint(w,c,inputs)
        val step=w.executionGraph[1]
        val changed=listOf(w.copy(id="other"),w.copy(name="other"),w.copy(inputContract=setOf("other")),
            w.copy(dataClassification=DataClassification.PUBLIC),w.copy(requiredReportSections=listOf("other")),
            w.copy(consequentialActions=setOf("other")),w.copy(escalationConditions=listOf("other")),
            w.copy(executionGraph=w.executionGraph.reversed()),w.copy(executionGraph=listOf(w.executionGraph[0],step.copy(id="other"))),
            w.copy(executionGraph=listOf(w.executionGraph[0],step.copy(kind=DepartmentWorkflow.StepKind.VERIFY))),
            w.copy(executionGraph=listOf(w.executionGraph[0],step.copy(capability="other"))),
            w.copy(executionGraph=listOf(w.executionGraph[0],step.copy(after=emptyList()))),
            w.copy(executionGraph=listOf(w.executionGraph[0],step.copy(producesSection=null))))
        for(value in changed)assertNotEquals(baseline,WorkflowExecutionBinding.fingerprint(value,c,inputs))
    }
    @Test fun exactInputContentAndTargetAreBoundButMapAndSetOrderAreStable() {
        val w=workflow();val c=contract();val baseline=WorkflowExecutionBinding.fingerprint(w,c,inputs)
        assertEquals(baseline,WorkflowExecutionBinding.fingerprint(w.copy(inputContract=linkedSetOf("content","target")),c,linkedMapOf("content" to "synthetic-content","target" to "synthetic-target")))
        for(value in listOf(inputs+mapOf("target" to "other"),inputs+mapOf("content" to "Synthetic-content"),inputs+mapOf("content" to "synthetic-content "),mapOf("target" to "synthetic-target")))
            assertNotEquals(baseline,WorkflowExecutionBinding.fingerprint(w,c,value))
        assertNotEquals(baseline,WorkflowExecutionBinding.fingerprint(w,c.copy(owner="other"),inputs))
    }
    @Test fun defensiveCopiesRetainOriginalTermsAfterCallerMutatesCollections() {
        val graph=workflow().executionGraph.toMutableList();val edges=mutableListOf("one");graph[1]=graph[1].copy(after=edges)
        val systems=mutableSetOf("device");val deliveries=mutableListOf("report");val original=workflow().copy(executionGraph=graph)
        val w=WorkflowExecutionBinding.workflowSnapshot(original)
        val c=WorkflowExecutionBinding.contractSnapshot(contract().copy(allowedSystems=systems,deliverables=deliveries))
        val mutableInputs=inputs.toMutableMap();val fixedInputs=mutableInputs.toMap();val hash=WorkflowExecutionBinding.fingerprint(w,c,fixedInputs)
        graph.clear();edges.clear();systems.clear();deliveries.clear();mutableInputs["target"]="other"
        assertEquals(hash,WorkflowExecutionBinding.fingerprint(w,c,fixedInputs))
        assertEquals(2,w.executionGraph.size);assertEquals(listOf("one"),w.executionGraph[1].after)
        assertEquals(setOf("device"),c.allowedSystems);assertEquals(listOf("report"),c.deliverables)
        assertFalse(hash.contains("synthetic"))
    }
}
