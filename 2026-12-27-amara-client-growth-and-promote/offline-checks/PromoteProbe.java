import co.sanaa.agent.core.promote.*;
import co.sanaa.agent.core.commerce.*;
import co.sanaa.agent.api.SokoListing;
import java.util.*;
import org.json.JSONObject;

// Offline reproduction for 554. Never send or call an external adapter.
class PromoteProbe {
    static final long H=3600000, start=1800000000000L;
    static final PromoteSchedule scheduler=PromoteSchedule.INSTANCE;
    static PromoteCampaign sample(int ads, int groups, PromoteStatus state, PromoteDiscount offer) {
        var targets=new ArrayList<PromoteTarget>();
        for(int i=1;i<=groups;i++) targets.add(new PromoteTarget(PromoteDestination.WHATSAPP_GROUPS,"group"+i,"device",H));
        targets.add(new PromoteTarget(PromoteDestination.TIKTOK,"@example","device",H));
        return new PromoteCampaign("fixture","Shop","polo",List.of("hat","belt"),start,3*H,ads,targets,offer,List.of(),state,start,"12:34",true,"Staff Polo Shirts","",null);
    }
    public static void main(String[] args) {
        for(int groups: new int[]{5,6,7}) {
            var c=sample(6,groups,PromoteStatus.DRAFT,null);
            var slots=scheduler.slots(c);
            var plan=PromoteAdmission.INSTANCE.plan(c,start,Map.of(),List.of(),Set.of(),List.of(),null,"Africa/Kampala",null,null,"Africa/Kampala",80,false);
            System.out.printf("6 ads, %d groups + TikTok. Blocker=%s, assigned=%s, supporting=%s%n",groups,plan.getBlocker(),
                slots.stream().map(s->s.getTarget().getTargetId()).toList(),slots.stream().map(s->s.getSupportingListingId()).filter(Objects::nonNull).toList());
            var unusedTargets=c.getTargets().stream().filter(t -> slots.stream().noneMatch(s -> s.getTarget().equals(t))).map(PromoteTarget::getTargetId).toList();
            var unusedItems=c.getSupportingListingIds().stream().filter(id -> slots.stream().noneMatch(s -> id.equals(s.getSupportingListingId()))).toList();
            System.out.println("Zero scheduled ads for destinations="+unusedTargets+", supporting items="+unusedItems);
        }
        var c=sample(6,6,PromoteStatus.CANCELLED,null);
        var receipts=new ArrayList<PromoteSlotReceipt>();
        for(int i=0;i<6;i++) receipts.add(new PromoteSlotReceipt(i,"group"+(i+1),start,i==0?SlotOutcome.CLAIMED:SlotOutcome.HELD,""));
        var result=PromoteProgress.Companion.from(c,receipts,start+10*H);
        System.out.printf("Cancelled with one previous claim after expiry. Pending=%d held=%d uncertain=%d verified=%d%n",result.getPending(),result.getHeld(),result.getUncertain(),result.getVerified());
        var discount=new PromoteDiscount("Weekend offer","120% off",null,null);
        var campaign=sample(6,6,PromoteStatus.DRAFT,discount);
        System.out.println("120% off campaign validation error="+campaign.validationError());
        var listing=new SokoListing("polo","Staff Polo Shirts","Cotton staff shirts",45000,"Clothing",1,0,20,"https://soko24.co/polo.jpg",new JSONObject().put("slug","staff-polo").put("shop_scope","12:34"));
        try {
            var built=PromoteCreativeBuilder.INSTANCE.build(campaign,scheduler.slots(campaign).get(0),listing,null,"Fixture shop","",start,null);
            System.out.println("Generated group caption includes 120% off="+(built!=null && built.getCaption().contains("120% off")));
        } catch (IllegalArgumentException blocked) {
            System.out.println("Invalid 120% campaign blocked before creative generation=true");
        }
        var repeat=sample(6,1,PromoteStatus.DRAFT,null);
        var shoes=new SokoListing("polo","Artemis Sneakers","Black sneakers",45000,"Shoes",1,0,20,"https://soko24.co/artemis.jpg",new JSONObject().put("slug","artemis").put("shop_scope","12:34"));
        for(var slot:scheduler.slots(repeat)) {
            if(slot.getTarget().getDestination()!=PromoteDestination.WHATSAPP_GROUPS) continue;
            var creative=PromoteCreativeBuilder.INSTANCE.build(repeat,slot,shoes,null,"Fixture shop","",start,null);
            var lines=creative.getCaption().lines().toList();
            System.out.printf("Group slot %d opening=%s, invitation=%s%n",slot.getIndex(),lines.get(0),lines.get(lines.size()-2));
        }
        for(String text : List.of("Is Artemis available?", "ARTEMIS 42", "Artemis size 42?", "Do you have Artemis in black?", "I do not want to buy Artemis", "My Artemis order is late", "How much is Artemis?", "How much is this?")) {
            var pol = new CommercialPolicy(1,3,0L, Set.of("Artemis"),Set.of("whatsapp"),"consented",null,"Africa/Kampala",4,2,172800000L,2,0L,0,604800000L,1,0L,true,true,true);
            var store = new RevenueStore();
            var metrics = new RevenueMetricEngine(store, () -> pol, Set.of("whatsapp_chat"));
            var ing = new RevenueIngestion(store,metrics,new OutreachGuard(store, ()->pol, contact->true));
            var observed = ing.observeInboundCustomerMessage("whatsapp","synthetic",null,text,"test",start,"com.whatsapp",RevenueMetricEngine.ContactKind.CUSTOMER,null,null);
            System.out.println(text+" -> "+(observed instanceof RevenueIngestion.IngestionResult.Refused r ? r.getReasonCode() : "RECORDED"));
        }
    }
}
