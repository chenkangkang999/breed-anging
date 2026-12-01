package com.neuedu.eldercare;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;

/** Table metadata supplies a strict column whitelist; request input is never used as SQL identifiers. */
@Component
public class Database {
  final JdbcTemplate jdbc;
  final TransactionTemplate transactions;
  final Map<String, LinkedHashMap<String,String>> schema = new LinkedHashMap<>();
  final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

  Database(JdbcTemplate jdbc, TransactionTemplate transactions) { this.jdbc=jdbc; this.transactions=transactions; }
  void table(String name, String textFields, String integerFields, String decimalFields) {
    LinkedHashMap<String,String> fields=new LinkedHashMap<>();
    for(String f:textFields.split(" ")) if(!f.isBlank()) fields.put(f,"VARCHAR(255)");
    for(String f:integerFields.split(" ")) if(!f.isBlank()) fields.put(f,"BIGINT");
    for(String f:decimalFields.split(" ")) if(!f.isBlank()) fields.put(f,"DECIMAL(12,2)");
    schema.put(name,fields);
    StringBuilder ddl=new StringBuilder("CREATE TABLE IF NOT EXISTS ec_").append(name).append(" (id BIGINT AUTO_INCREMENT PRIMARY KEY");
    fields.forEach((k,v)->ddl.append(", ").append(snake(k)).append(" ").append(v));
    ddl.append(")"); jdbc.execute(ddl.toString());
  }
  static String snake(String s) { return s.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT); }
  @PostConstruct
  void initialize() {
    table("users","username nickname passwordHash role sex email phoneNumber status", "", "");
    table("customers","customerName customerSex idcard roomNo buildingNo checkinDate expirationDate contactTel psychosomaticState attention birthday bloodType filepath status","customerAge bedId userId levelId","height weight");
    table("beds","roomNo bedNo floor status remarks","","");
    table("bed_history","startDate endDate bedDetails","customerId bedId active","");
    table("care_items","serialNumber nursingName message status executionCycle","executionTimes","servicePrice");
    table("care_levels","levelName levelStatus","","");
    table("level_items","","levelId itemId","");
    table("services","buyTime maturityTime","customerId itemId levelId nurseNumber","");
    table("care_records","nursingTime nursingContent","customerId itemId nursingCount userId serviceId","");
    table("outings","outgoingReason outgoingTime expectedReturnTime actualReturnTime escorted relation escortedTel auditPerson auditTime remarks","customerId auditStatus createdBy","");
    table("checkouts","retreatTime retreatType retreatReason auditPerson auditTime remarks","customerId auditStatus createdBy","");
    table("foods","foodName foodType foodImg","isHalal","price");
    table("meals","weekDay taste","foodId mealType","");
    table("preferences","preferences attention remark","customerId","");
    uniqueIndex("ec_username_idx","users","username");
    uniqueIndex("ec_service_idx","services","customer_id,item_id");
    uniqueIndex("ec_level_item_idx","level_items","level_id,item_id");
    uniqueIndex("ec_preference_idx","preferences","customer_id");
    uniqueIndex("ec_item_serial_idx","care_items","serial_number");
    if(jdbc.queryForObject("SELECT COUNT(*) FROM ec_users",Long.class)==0) mutate(()->{ seed(); return null; });
  }
  void uniqueIndex(String name,String table,String columns) {
    Boolean exists=jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection->{
      try(var indexes=connection.getMetaData().getIndexInfo(connection.getCatalog(),null,"ec_"+table,false,false)) {
        while(indexes.next())if(name.equalsIgnoreCase(indexes.getString("INDEX_NAME")))return true;
        return false;
      }
    });
    if(!Boolean.TRUE.equals(exists))jdbc.execute("CREATE UNIQUE INDEX "+name+" ON ec_"+table+"("+columns+")");
  }
  public synchronized <T> T mutate(Supplier<T> action) { return transactions.execute(status->action.get()); }
  public List<Map<String,Object>> all(String table) {
    LinkedHashMap<String,String> fields=schema.get(table); if(fields==null)throw new IllegalArgumentException("unknown table");
    return jdbc.query("SELECT * FROM ec_"+table+" ORDER BY id", (rs,n)->{
      Map<String,Object> row=new LinkedHashMap<>(); row.put("id",rs.getLong("id"));
      fields.forEach((f,t)->{try {Object value=rs.getObject(snake(f)); row.put(f,value); }catch(Exception e){throw new IllegalStateException(e);}});
      if(table.equals("bed_history")) row.put("active",Objects.equals(row.get("active"),1L));
      return row;
    });
  }
  public Map<String,Object> get(String table,long id) { return all(table).stream().filter(r->number(r.get("id"))==id).findFirst().orElseThrow(()->new ApiException(404,"记录不存在")); }
  public Map<String,Object> insert(String table,Map<String,Object> input) {
    var cols=columns(table,input); if(cols.isEmpty())throw new ApiException(400,"请填写数据");
    String sql="INSERT INTO ec_"+table+" ("+String.join(",",cols.keySet().stream().map(Database::snake).toList())+") VALUES ("+String.join(",",Collections.nCopies(cols.size(),"?"))+")";
    KeyHolder keys=new GeneratedKeyHolder();
    jdbc.update(con->{PreparedStatement ps=con.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS); int i=1;for(Object value:cols.values())ps.setObject(i++,value);return ps;},keys);
    return get(table,Objects.requireNonNull(keys.getKey()).longValue());
  }
  public Map<String,Object> update(String table,long id,Map<String,Object> input) {
    get(table,id); var cols=columns(table,input); if(cols.isEmpty())return get(table,id);
    String sql="UPDATE ec_"+table+" SET "+String.join(",",cols.keySet().stream().map(f->snake(f)+"=?").toList())+" WHERE id=?";
    List<Object> vals=new ArrayList<>(cols.values());vals.add(id);jdbc.update(sql,vals.toArray());return get(table,id);
  }
  LinkedHashMap<String,Object> columns(String table,Map<String,Object> input) {
    LinkedHashMap<String,Object> out=new LinkedHashMap<>();
    schema.get(table).forEach((f,t)->{if(input.containsKey(f)){Object v=input.get(f); if(v instanceof Boolean b)v=b?1L:0L; if(v instanceof String s && s.isBlank() && !t.startsWith("VARCHAR"))v=null; out.put(f,v);}});return out;
  }
  public void delete(String table,long id) {get(table,id);jdbc.update("DELETE FROM ec_"+table+" WHERE id=?",id);}
  public static long number(Object value) {if(value==null||value.toString().isBlank())return 0;try{return Long.parseLong(value.toString());}catch(Exception e){throw new ApiException(400,"数字格式不正确");}}
  public static String text(Object value) {return value==null?"":value.toString().strip();}
  public static Map<String,Object> map(Object... values) {Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}

  void seed() {
    insert("users",map("username","admin","nickname","林知夏","passwordHash",passwords.encode("Admin@123"),"role","ADMIN","sex","女","email","admin@eldercare.local","phoneNumber","13800000001","status","启用"));
    insert("users",map("username","care","nickname","陈雨晴","passwordHash",passwords.encode("Care@123"),"role","CARE","sex","女","email","care@eldercare.local","phoneNumber","13800000002","status","启用"));
    insert("users",map("username","care02","nickname","周明远","passwordHash",passwords.encode("Care@123"),"role","CARE","sex","男","email","care02@eldercare.local","phoneNumber","13800000003","status","启用"));
    insert("users",map("username","care03","nickname","杨舒宁","passwordHash",passwords.encode("Care@123"),"role","CARE","sex","女","email","care03@eldercare.local","phoneNumber","13800000004","status","启用"));
    for(int floor=1;floor<=3;floor++)for(int room=1;room<=4;room++)for(int b=1;b<=2;b++)insert("beds",map("roomNo",floor+"0"+room,"bedNo",floor+"0"+room+"-"+String.format("%02d",b),"floor",floor+"F","status","空闲","remarks",b==1?"临窗 · 向阳":"静谧 · 园景"));
    String[] names={"晨间生活照料","血压健康监测","康复步行训练","协助沐浴","营养进食照护","睡前健康巡护","口腔清洁护理","陪伴心理关怀"};
    double[] prices={20,12,35,40,25,15,10,30};
    for(int i=0;i<names.length;i++)insert("care_items",map("serialNumber","HL"+String.format("%03d",i+1),"nursingName",names[i],"servicePrice",prices[i],"message",new String[]{"起居整理、穿衣及仪容照护","记录每日血压，关注身体变化","在安全陪同下完成步行康复","按个人情况提供安全沐浴服务","提供进食协助与营养观察","晚间状态巡查与舒适照护","协助完成口腔卫生清洁","倾听交流，陪伴日常生活"}[i],"status","启用","executionCycle",i==3?"每周":"每日","executionTimes",i==1?2:1));
    String[] levels={"自理照护","半自理照护","全程照护"};
    for(int i=0;i<levels.length;i++){insert("care_levels",map("levelName",levels[i],"levelStatus","启用")); for(long item:new long[][]{{2,6,8},{1,2,3,6},{1,2,4,5,6,7}}[i])insert("level_items",map("levelId",i+1,"itemId",item));}
    LocalDate today=LocalDate.now();
    String[] customerNames={"张建国","李淑珍","王德明","赵秀兰","刘志远","陈桂芳","周文华","吴佩兰","郑国安","孙静宜","许德海","林月英"};
    for(int i=0;i<customerNames.length;i++) {
      long bed=i+1,user=2+i%3,level=1+i%3;LocalDate start=today.minusDays(20+i*7);
      Map<String,Object> b=get("beds",bed);
      insert("customers",map("customerName",customerNames[i],"customerAge",68+i%13,"customerSex",i%2==0?"男":"女","idcard","320102195001"+String.format("%06d",1000+i),"roomNo",b.get("roomNo"),"buildingNo","颐养一号楼","checkinDate",start.toString(),"expirationDate",today.plusMonths(8+i%4).toString(),"contactTel","1390000"+String.format("%04d",1000+i),"bedId",bed,"psychosomaticState",i%3==0?"生活自理，精神良好":"状态平稳，需日常照护","attention",i%3==1?"注意低盐饮食，定时监测血压":"按护理计划温和陪护","birthday","1950-06-15","height",i%2==0?172:160,"weight",i%2==0?68:55,"bloodType",i%2==0?"A":"O","filepath","","userId",user,"levelId",level,"status","在住"));
      update("beds",bed,map("status","有人"));insert("bed_history",map("customerId",i+1,"bedId",bed,"startDate",start.toString(),"endDate",today.plusMonths(8+i%4).toString(),"bedDetails","首次入住 · "+b.get("bedNo"),"active",1));
      for(var relation:all("level_items"))if(number(relation.get("levelId"))==level)insert("services",map("customerId",i+1,"itemId",relation.get("itemId"),"levelId",level,"nurseNumber",i==0?8:30+i*2,"buyTime",start.toString(),"maturityTime",i==0?today.plusDays(6).toString():today.plusMonths(3).toString()));
      insert("preferences",map("customerId",i+1,"preferences",i%2==0?"清淡、软食":"少盐、温热","attention",i%3==1?"低糖，避免坚硬食物":"均衡营养，适量水果","remark","家属已确认饮食偏好"));
    }
    for(int i=0;i<15;i++) {
      long cust=1+i%6; var svc=all("services").stream().filter(s->number(s.get("customerId"))==cust).findFirst().orElseThrow();
      insert("care_records",map("customerId",cust,"itemId",svc.get("itemId"),"nursingTime",today.minusDays(i/5).toString()+"T"+String.format("%02d",8+i%5)+":00","nursingContent",new String[]{"按计划完成护理，长者状态平稳。","已完成健康监测，记录结果并与长者交流。","护理完成，长者配合良好，无不适。"}[i%3],"nursingCount",1,"userId",get("customers",cust).get("userId"),"serviceId",svc.get("id")));
      update("services",number(svc.get("id")),map("nurseNumber",number(svc.get("nurseNumber"))-1));
    }
    insert("outings",map("customerId",2,"outgoingReason","家属陪同复诊","outgoingTime",today.toString(),"expectedReturnTime",today.plusDays(1).toString(),"actualReturnTime",null,"escorted","李女士","relation","女儿","escortedTel","13912345678","auditStatus",1,"auditPerson","林知夏","auditTime",today.toString(),"remarks","家属已确认陪同","createdBy",3));update("beds",2,map("status","外出"));
    insert("outings",map("customerId",1,"outgoingReason","与家人团聚","outgoingTime",today.plusDays(1).toString(),"expectedReturnTime",today.plusDays(2).toString(),"escorted","张先生","relation","儿子","escortedTel","13987654321","auditStatus",0,"remarks","晚餐前返回","createdBy",2));
    insert("checkouts",map("customerId",4,"retreatTime",today.plusDays(7).toString(),"retreatType","正常退住","retreatReason","计划回家由家人照护","auditStatus",0,"remarks","与家属核对退住事项","createdBy",2));
    String[] foods={"山药小米粥","清蒸鲈鱼","时蔬豆腐羹","燕麦牛奶","香菇鸡肉饭","南瓜蒸蛋","红枣银耳羹","青菜肉末面","清炒西兰花"};
    for(int i=0;i<foods.length;i++)insert("foods",map("foodName",foods[i],"foodType",i%3==0?"主食":i%3==1?"荤菜":"素菜","price",8+i*2,"isHalal",i==1?1:0,"foodImg",""));
    String[] days={"周一","周二","周三","周四","周五","周六","周日"};
    for(int day=0;day<7;day++)for(int meal=1;meal<=3;meal++)for(int dish=0;dish<2;dish++)insert("meals",map("weekDay",days[day],"foodId",1+(day+meal*2+dish)%foods.length,"mealType",meal,"taste",dish==0?"少盐":"清淡"));
  }
}
