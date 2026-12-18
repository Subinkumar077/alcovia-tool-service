package com.alcovia.tools;
import java.time.*;
import java.util.*;
import static com.alcovia.tools.Values.*;

/** Dependency-free smoke tests for the exact domain classes used by Spring. */
public class CoreCheck {
    static int checks;
    static void check(boolean ok,String message) { checks++; if(!ok) throw new AssertionError(message); }
    static class Memory implements ActionJournal {
        final List<Map<String,Object>> entries=new ArrayList<>();
        public List<Map<String,Object>> read(){return List.copyOf(entries);}
        public void append(Map<String,Object> e){entries.add(e);}
        public void clear(){entries.clear();}
    }
    static Map<String,Object> student(String id,String name,String parent) {return map("student_id",id,"name",name,"grade",8,"parent_ids",List.of(parent),"coach_id","C1","status","active","phone","secret");}
    static Map<String,Object> session(String id,String student,String start) {return map("session_id",id,"student_id",student,"mentor_id","M1","mentor_name","Mentor","type","mentor_1on1","start",start,"duration_min",45,"status","scheduled","internal_note","SECRET","summary_for_family","");}
    static Map<String,Object> faq(String id,String q,String a,String date,String audience){return map("faq_id",id,"question",q,"answer",a,"updated_at",date,"audience",audience);}
    static Map<String,Object> call(ToolService s,String tool,String who,String role,Object... args){return s.call(tool,map("caller_id",who,"role",role,"args",map(args)));}
    @SuppressWarnings("unchecked") static Map<String,Object> obj(Object o){return (Map<String,Object>)o;}
    static List<Map<String,Object>> rows(Map<String,Object> r,String k){check(Boolean.TRUE.equals(r.get("ok")),r.toString());return objects(obj(r.get("data")).get(k));}
    static void error(Map<String,Object> r,String code){check(Boolean.FALSE.equals(r.get("ok"))&&code.equals(obj(r.get("error")).get("code")),r.toString());}
    public static void main(String[] args){
        var a=student("ST1","Alex A","P1");var b=student("ST2"," alex B","P2");
        var first=session("S1","ST1","2026-12-22T18:00:00+05:30");var second=session("S2","ST2","2026-12-23T16:00:00+05:30");
        var d=new Dataset(List.of(a,b),List.of(map("parent_id","P1","student_ids",List.of("ST1")),map("parent_id","P2","student_ids",List.of("ST2"))),List.of(map("coach_id","C1","student_ids",List.of("ST1","ST2"))),List.of(),List.of(first,second,first),List.of(map("log_id","L1","student_id","st1","date","17/12/2026","text","done")),List.of(faq("F1","What is the refund policy?","old","2025-01-01","all"),faq("F2","What is the refund policy?","new","2026-01-01","all"),faq("F3","What is the escalation SLA?","internal","2026-01-01","internal")),OffsetDateTime.parse("2026-12-21T10:00:00+05:30"),ZoneId.of("Asia/Kolkata"));
        var journal=new Memory(); var s=new ToolService(d,journal);
        check(ToolCatalog.definitions().size()==8,"eight tools");
        check(rows(call(s,"list_students","P1","parent"),"students").size()==1,"scope");
        check(!call(s,"list_students","P1","parent").toString().contains("secret"),"redaction");
        error(call(s,"list_students","C1","coach","name","alex"),"needs_clarification");
        error(call(s,"list_sessions","P1","parent","student_id","ST2"),"forbidden");
        error(call(s,"list_students","P1","coach"),"forbidden");
        check(rows(call(s,"list_sessions","P1","parent","student_id","ST1"),"sessions").size()==1,"dedup");
        check(!call(s,"list_sessions","P1","parent","student_id","ST1").toString().contains("SECRET"),"notes");
        check(rows(call(s,"get_progress","P1","parent","student_id","ST1","from","2026-12-17","to","2026-12-17"),"entries").getFirst().get("date").equals("2026-12-17"),"normalize dates");
        error(call(s,"get_roadmap","P1","parent","student_id","ST1"),"not_found");
        check(rows(call(s,"search_faqs","P1","parent","query","refund policy"),"results").getFirst().get("faq_id").equals("F2"),"latest FAQ");
        error(call(s,"search_faqs","P1","parent","query","escalation SLA"),"not_found");
        check(rows(call(s,"search_faqs","C1","coach","query","escalation SLA"),"results").size()==1,"internal role");
        error(call(s,"reschedule_session","P1","parent","session_id","S1","new_datetime","2026-12-23T16:30:00+05:30"),"invalid_request");
        error(call(s,"reschedule_session","P1","parent","session_id","S1","new_datetime","2026-12-31T16:30:00+05:30"),"invalid_request");
        check(journal.entries.isEmpty(),"no rejected action logged");
        for(int i=0;i<3;i++) check(Boolean.TRUE.equals(call(s,"reschedule_session","P1","parent","session_id","S1","new_datetime","2026-12-2"+(4+i)+"T18:00:00+05:30").get("ok")),"valid change");
        error(call(s,"reschedule_session","P1","parent","session_id","S1","new_datetime","2026-12-27T18:00:00+05:30"),"invalid_request");
        check(journal.entries.size()==3,"quota");
        s=new ToolService(d,journal);
        check(rows(call(s,"list_sessions","P1","parent","student_id","ST1"),"sessions").getFirst().get("start").equals("2026-12-26T18:00:00+05:30"),"replay");
        check(Boolean.TRUE.equals(call(s,"escalate_to_coach","P1","parent","student_id","ST1","reason","mentor_change","summary","request").get("ok")),"escalate");
        check(Boolean.TRUE.equals(call(s,"log_feedback","P1","parent","student_id","ST1","text","hello").get("ok")),"feedback");
        s.reset(); check(journal.entries.isEmpty(),"reset log");
        check(rows(call(s,"list_sessions","P1","parent","student_id","ST1"),"sessions").getFirst().get("start").equals(first.get("start")),"reset data");
        System.out.println("PASS: "+checks+" dependency-free assertions");
    }
}
