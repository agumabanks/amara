package co.sanaa.agent.core.commerce;
import java.util.List;
// Empty store for a single synthetic inquiry per test. Only use in a temporary JVM.
public class RevenueStore {
    public QualifiedInquiry findInquiry(String key) {return null;}
    public List<QualifiedInquiry> inquiries(long from,long to) {return List.of();}
    public boolean insertInquiry(QualifiedInquiry q,long now) {return true;}
    public Opportunity ensureOpportunity(String contact,String product,String source,long at){return null;}
}
