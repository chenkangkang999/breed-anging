package com.neuedu.eldercare;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import static com.neuedu.eldercare.Database.*;

@Service
public class EldercareService {
  final Database db;
  private record AccountIdentity(String username, String role, String status, String passwordHash) {}
  private record Session(long userId, Instant expiresAt, AccountIdentity identity) {}
  private final Map<String,Session> sessions = new ConcurrentHashMap<>();
  private final AtomicReference<Instant> nextSessionCleanup = new AtomicReference<>(Instant.EPOCH);
  private final SecureRandom random = new SecureRandom();
  private final DemoAccounts demoAccounts;
  final Map<String,String> resources=Map.of("customers","customers","care-items","care_items","care-levels","care_levels","users","users","foods","foods","meals","meals","preferences","preferences");

  @Autowired
  EldercareService(Database db, DemoAccounts demoAccounts) {
    this.db = db;
    this.demoAccounts = demoAccounts;
  }

  EldercareService(Database db) {
    this(db, new DemoAccounts(db.demoEnabled));
  }
  static void require(boolean ok,String message){if(!ok)throw new ApiException(400,message);}
  static void required(Map<String,Object> data,String...fields){for(String field:fields)require(!text(data.get(field)).isEmpty(),"请填写必填项："+field);}
  static LocalDate date(Object v,String label){try{return LocalDate.parse(text(v).substring(0,10));}catch(Exception e){throw new ApiException(400,label+"格式应为yyyy-MM-dd");}}
  static LocalDateTime dateTime(Object v,String label){String value=text(v);try{return value.length()==10?LocalDate.parse(value).atStartOfDay():LocalDateTime.parse(value);}catch(DateTimeParseException e){throw new ApiException(400,label+"格式应为yyyy-MM-ddTHH:mm");}}
  static void dates(Map<String,Object> m,String start,String end){LocalDate s=date(m.get(start),start), e=date(m.get(end),end);require(!e.isBefore(s),"结束日期不能早于开始日期");}
  static void positive(Object value,String label){require(number(value)>0,label+"必须为正整数");}
  static void decimal(Object value,String label){try{require(new BigDecimal(text(value)).signum()>=0,label+"不可小于0");}catch(NumberFormatException e){throw new ApiException(400,label+"格式错误");}}
  static void oneOf(Object value,String field,String...allowed){require(Arrays.asList(allowed).contains(text(value)),field+"取值不正确");}
  public Map<String,Object> safeUser(Map<String,Object> user){Map<String,Object> clean=new LinkedHashMap<>(user);clean.remove("passwordHash");return clean;}
  public Map<String,Object> login(Map<String,Object> data) {
    clearExpiredSessions(Instant.now());
    String username = text(data.get("username")), pass = text(data.get("password"));
    if (demoAccounts.blocksPassword(pass) || pass.getBytes(StandardCharsets.UTF_8).length > 72) {
      throw invalidCredentials();
    }
    var user = db.findBy("users", "username", username).stream()
        .filter(account -> username.equals(text(account.get("username"))))
        .findFirst().orElseThrow(EldercareService::invalidCredentials);
    var verified = accountIdentity(user);
    if (!db.passwords.matches(pass, verified.passwordHash())) throw invalidCredentials();
    if (!"启用".equals(verified.status())) throw new ApiException(403, "该用户已停用");
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    long id = number(user.get("id"));
    // Verify the current identity and issue the token under the same monitor as account writes.
    synchronized (db) {
      var latest = findAccount(id).orElseThrow(EldercareService::invalidCredentials);
      if (!verified.equals(accountIdentity(latest))) throw invalidCredentials();
      sessions.put(token, new Session(id, Instant.now().plus(Duration.ofHours(12)), verified));
      return map("token", token, "user", safeUser(latest));
    }
  }

  public Map<String,Object> current(String authorization) {
    Instant now = Instant.now();
    clearExpiredSessions(now);
    String token = authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7) : "";
    Session session = sessions.get(token);
    if (session == null) throw new ApiException(401, "登录已过期，请重新登录");
    if (!now.isBefore(session.expiresAt())) {
      sessions.remove(token, session);
      throw new ApiException(401, "登录已过期，请重新登录");
    }
    var user = findAccount(session.userId());
    if (user.isEmpty() || !session.identity().equals(accountIdentity(user.get()))) {
      sessions.remove(token, session);
      throw new ApiException(401, "登录用户已失效，请重新登录");
    }
    return user.get();
  }

  private static ApiException invalidCredentials() {
    return new ApiException(401, "账号或密码不正确");
  }

  private Optional<Map<String,Object>> findAccount(long id) {
    return db.findBy("users", "id", id).stream().findFirst();
  }

  private static AccountIdentity accountIdentity(Map<String,Object> user) {
    return new AccountIdentity(text(user.get("username")), text(user.get("role")),
        text(user.get("status")), text(user.get("passwordHash")));
  }

  private void clearExpiredSessions(Instant now) {
    Instant next = nextSessionCleanup.get();
    if (!now.isBefore(next) && nextSessionCleanup.compareAndSet(next, now.plusSeconds(60))) {
      sessions.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt()));
    }
  }

  private void revokeSessionsAfterCommit(long userId) {
    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
      @Override
      public void afterCommit() {
        sessions.entrySet().removeIf(entry -> entry.getValue().userId() == userId);
      }
    });
  }
  public void logout(String auth){if(auth!=null&&auth.startsWith("Bearer "))sessions.remove(auth.substring(7));}
  static boolean admin(Map<String,Object> user){return "ADMIN".equals(user.get("role"));}
  static void adminOnly(Map<String,Object> user){if(!admin(user))throw new ApiException(403,"仅管理员可执行此操作");}
  void scopeCustomer(Map<String,Object> user,long customerId){Map<String,Object> c=db.get("customers",customerId);if(!admin(user)&&number(c.get("userId"))!=number(user.get("id")))throw new ApiException(403,"只能操作本人服务的客户");}
  Map<String,Object> activeCustomer(Map<String,Object> user,long id){db.lockRow("customers",id);scopeCustomer(user,id);var c=db.get("customers",id);require(!"退住".equals(c.get("status")),"客户已退住");return c;}
  List<Map<String,Object>> levels(){List<Map<String,Object>> rows=db.all("care_levels");List<Map<String,Object>> links=db.all("level_items");for(var row:rows)row.put("itemIds",links.stream().filter(l->number(l.get("levelId"))==number(row.get("id"))).map(l->l.get("itemId")).toList());return rows;}
  public Map<String,Object> state(Map<String,Object> user){
    return state(user,true);
  }
  public Map<String,Object> state(Map<String,Object> user,boolean includeCareRecords){
    Map<String,Object> state=new LinkedHashMap<>();List<Map<String,Object>> customers=db.all("customers");
    if(!admin(user))customers=customers.stream().filter(c->number(c.get("userId"))==number(user.get("id"))).toList();
    Set<Long> ids=new HashSet<>();for(var c:customers)ids.add(number(c.get("id")));
    state.put("customers",customers);state.put("beds",db.all("beds"));state.put("careItems",db.all("care_items"));state.put("careLevels",levels());
    for(String[] entry:new String[][]{{"bedHistory","bed_history"},{"services","services"},{"careRecords","care_records"},{"outings","outings"},{"checkouts","checkouts"},{"preferences","preferences"}}){
      if(!includeCareRecords&&entry[0].equals("careRecords"))continue;
      var rows=db.all(entry[1]);state.put(entry[0],admin(user)?rows:rows.stream().filter(r->ids.contains(number(r.get("customerId")))).toList());
    }
    if(!includeCareRecords)state.put("todayCareRecordCount",todayCareRecordCount(user));
    state.put("users",db.all("users").stream().filter(u->admin(user)||number(u.get("id"))==number(user.get("id"))).map(this::safeUser).toList());state.put("foods",db.all("foods"));state.put("meals",db.all("meals"));return state;
  }
  private long todayCareRecordCount(Map<String,Object> user){
    LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
    String start=today.toString(),end=today.plusDays(1).toString();
    if(admin(user)){
      return db.jdbc.queryForObject("SELECT COUNT(*) FROM ec_care_records WHERE nursing_time>=? AND nursing_time<?",Long.class,start,end);
    }
    return db.jdbc.queryForObject("""
        SELECT COUNT(*) FROM ec_care_records r JOIN ec_customers c ON c.id=r.customer_id
        WHERE c.user_id=? AND r.nursing_time>=? AND r.nursing_time<?
        """,Long.class,number(user.get("id")),start,end);
  }
  String table(String resource){String table=resources.get(resource);if(table==null)throw new ApiException(404,"接口不存在");return table;}
  public Object create(Map<String,Object> user,String resource,Map<String,Object> data){adminOnly(user);return db.mutate(()->{
    String table=table(resource);Map<String,Object> m=new LinkedHashMap<>(data);
    return switch(table){
      case "customers" -> createCustomer(m);
      case "users" -> safeUser(saveUser(user,null,m));
      case "care_levels" -> saveLevel(null,m);
      default -> {validateSimple(table,m,null);yield db.insert(table,m);}
    };
  });}
  public Object update(Map<String,Object> user,String resource,long id,Map<String,Object> data){adminOnly(user);return db.mutate(()->{
    String table=table(resource);if(table.equals("meals"))db.lockMealSchedule();db.lockRow(table,id);var old=db.get(table,id);Map<String,Object> m=new LinkedHashMap<>(old);m.putAll(data);m.remove("id");
    return switch(table){
      case "customers" -> updateCustomer(id,m,data);
      case "users" -> {
        var updated = saveUser(user,id,m);
        if (!accountIdentity(old).equals(accountIdentity(updated))) revokeSessionsAfterCommit(id);
        yield safeUser(updated);
      }
      case "care_levels" -> saveLevel(id,m);
      default -> {validateSimple(table,m,id);yield db.update(table,id,m);}
    };
  });}
  public Object delete(Map<String,Object> user,String resource,long id){adminOnly(user);return db.mutate(()->{
    String table=table(resource);if(table.equals("meals")||table.equals("foods"))db.lockMealSchedule();db.lockRow(table,id);db.get(table,id);
    switch(table){
      case "customers" -> {releaseBed(id);for(String child:List.of("bed_history","services","care_records","outings","checkouts","preferences"))for(var r:db.findBy(child,"customerId",id))db.delete(child,number(r.get("id")));}
      case "users" -> {
        require(number(user.get("id"))!=id,"不能删除当前登录用户");
        require(db.all("customers").stream().noneMatch(c->number(c.get("userId"))==id),"请先移除该管家服务的客户");
        revokeSessionsAfterCommit(id);
      }
      case "care_items" -> {require(db.all("services").stream().noneMatch(s->number(s.get("itemId"))==id),"该项目仍有客户服务，请先移除服务");for(var r:db.all("level_items"))if(number(r.get("itemId"))==id)db.delete("level_items",number(r.get("id")));}
      case "care_levels" -> {require(db.all("customers").stream().noneMatch(c->number(c.get("levelId"))==id),"该级别仍有客户使用，请先调整客户护理级别");for(var r:db.all("level_items"))if(number(r.get("levelId"))==id)db.delete("level_items",number(r.get("id")));}
      case "foods" -> {require(db.all("meals").stream().noneMatch(m->number(m.get("foodId"))==id),"食品已加入膳食日历，请先移除关联安排");}
    }
    db.delete(table,id);return map("message","已删除");
  });}
  Map<String,Object> createCustomer(Map<String,Object> m){
    validateCustomer(m,null);long bedId=number(m.get("bedId"));var bed=db.get("beds",bedId);require("空闲".equals(bed.get("status")),"该床位已被占用，请重新选择");
    m.put("status","在住");m.put("roomNo",bed.get("roomNo"));m.putIfAbsent("buildingNo","颐养一号楼");
    if(number(m.get("userId"))>0)validateCaregiver(number(m.get("userId")));
    if(number(m.get("levelId"))>0)validateLevel(number(m.get("levelId")));
    // Claim by conditional UPDATE before inserting the resident; a competing transaction can never also win.
    db.claimBed(bedId);var c=db.insert("customers",m);
    db.insert("bed_history",map("customerId",c.get("id"),"bedId",bedId,"startDate",m.get("checkinDate"),"endDate",m.get("expirationDate"),"bedDetails","入住登记 · "+bed.get("bedNo"),"active",1));return c;
  }
  Map<String,Object> updateCustomer(long id,Map<String,Object> m,Map<String,Object> input){
    var old=db.get("customers",id);require(number(m.get("bedId"))==number(old.get("bedId")),"请通过调换床位操作变更床位");m.put("status",old.get("status"));m.put("roomNo",old.get("roomNo"));
    validateCustomer(m,id);if(number(m.get("userId"))>0)validateCaregiver(number(m.get("userId")));
    if(input.containsKey("levelId")&&number(input.get("levelId"))!=number(old.get("levelId")))setLevelInternal(id,input.get("levelId"));
    var result=db.update("customers",id,m);
    for(var h:db.findBy("bed_history","customerId",id))if(Boolean.TRUE.equals(h.get("active")))db.update("bed_history",number(h.get("id")),map("endDate",m.get("expirationDate")));return result;
  }
  void validateCustomer(Map<String,Object> m,Long id){required(m,"customerName","customerSex","idcard","checkinDate","expirationDate","contactTel","bedId");require(text(m.get("customerName")).length()<=30,"姓名不超过30字");oneOf(m.get("customerSex"),"性别","男","女");long age=number(m.get("customerAge"));require(age>=1&&age<=120,"年龄应在1至120之间");require(text(m.get("idcard")).matches("[0-9]{17}[0-9Xx]"),"身份证号应为18位");require(text(m.get("contactTel")).matches("[0-9+() -]{6,20}"),"联系电话格式不正确");dates(m,"checkinDate","expirationDate");require(db.all("customers").stream().noneMatch(c->(id==null||number(c.get("id"))!=id)&&text(c.get("idcard")).equals(text(m.get("idcard")))),"身份证号已登记");}
  Map<String,Object> saveUser(Map<String,Object> actor,Long id,Map<String,Object> m){required(m,"username","nickname","role","phoneNumber");require(text(m.get("username")).matches("[a-zA-Z0-9_-]{3,30}"),"账号应为3至30位字母、数字、下划线");oneOf(m.get("role"),"角色","ADMIN","CARE");m.putIfAbsent("status","启用");oneOf(m.get("status"),"状态","启用","停用");if(!text(m.get("sex")).isEmpty())oneOf(m.get("sex"),"性别","男","女");require(text(m.get("phoneNumber")).matches("[0-9+() -]{6,20}"),"电话号码格式不正确");
    require(db.all("users").stream().noneMatch(u->(id==null||number(u.get("id"))!=id)&&text(u.get("username")).equals(text(m.get("username")))),"账号已存在");
    if(id!=null&&id==number(actor.get("id")))require("ADMIN".equals(m.get("role"))&&"启用".equals(m.get("status")),"当前管理员不能停用自己或修改自己的角色");
    if(id!=null&&(!"CARE".equals(m.get("role"))||!"启用".equals(m.get("status"))))require(db.all("customers").stream().noneMatch(c->number(c.get("userId"))==id),"请先移除该管家服务的客户");
    m.remove("passwordHash");
    String pass = text(m.remove("password"));
    if (id == null || !pass.isEmpty()) {
      require(pass.length() >= 8 && pass.getBytes(StandardCharsets.UTF_8).length <= 72, "密码至少为8个字符，编码后不可超过72字节");
      require(!demoAccounts.blocksPassword(pass), "演示密码已禁用，请设置其他密码");
      m.put("passwordHash", db.passwords.encode(pass));
    }
    return id == null ? db.insert("users",m) : db.update("users",id,m);
  }
  Map<String,Object> saveLevel(Long id,Map<String,Object> m){required(m,"levelName");m.putIfAbsent("levelStatus","启用");oneOf(m.get("levelStatus"),"级别状态","启用","停用");List<Long> items=new ArrayList<>();if(m.containsKey("itemIds")){require(m.get("itemIds") instanceof Collection<?>,"itemIds应为数组");for(Object v:(Collection<?>)m.get("itemIds")){long item=number(v);db.get("care_items",item);if(!items.contains(item))items.add(item);}}
    var level=id==null?db.insert("care_levels",m):db.update("care_levels",id,m);long levelId=number(level.get("id"));
    if(m.containsKey("itemIds")){for(var link:db.all("level_items"))if(number(link.get("levelId"))==levelId)db.delete("level_items",number(link.get("id")));for(long item:items)db.insert("level_items",map("levelId",levelId,"itemId",item));}
    return levels().stream().filter(l->number(l.get("id"))==levelId).findFirst().orElseThrow();
  }
  void validateSimple(String table,Map<String,Object> m,Long id){switch(table){
    case "care_items" -> {required(m,"serialNumber","nursingName","servicePrice");m.putIfAbsent("status","启用");m.putIfAbsent("executionCycle","每日");m.putIfAbsent("executionTimes",1);oneOf(m.get("status"),"项目状态","启用","停用");positive(m.get("executionTimes"),"执行次数");decimal(m.get("servicePrice"),"价格");require(db.all("care_items").stream().noneMatch(r->(id==null||number(r.get("id"))!=id)&&text(r.get("serialNumber")).equals(text(m.get("serialNumber")))),"护理编号已存在");}
    case "foods" -> {required(m,"foodName","foodType","price");decimal(m.get("price"),"价格");m.putIfAbsent("isHalal",0);require(number(m.get("isHalal"))==0||number(m.get("isHalal"))==1,"清真标记应为0或1");}
    case "meals" -> {required(m,"weekDay","foodId","mealType");oneOf(m.get("weekDay"),"星期","周一","周二","周三","周四","周五","周六","周日");require(number(m.get("mealType"))>=1&&number(m.get("mealType"))<=3,"餐次应为1、2或3");db.get("foods",number(m.get("foodId")));}
    case "preferences" -> {positive(m.get("customerId"),"客户");db.get("customers",number(m.get("customerId")));require(db.all("preferences").stream().noneMatch(r->(id==null||number(r.get("id"))!=id)&&number(r.get("customerId"))==number(m.get("customerId"))),"该客户已有饮食偏好，请直接修改");}
  }}
  void validateCaregiver(long id){var u=db.get("users",id);require("CARE".equals(u.get("role"))&&"启用".equals(u.get("status")),"请选择启用的健康管家");}
  void validateLevel(long id){var l=db.get("care_levels",id);require("启用".equals(l.get("levelStatus")),"护理级别已停用");}
  public Object assign(Map<String,Object> user,long customerId,Map<String,Object> data){adminOnly(user);return db.mutate(()->{activeCustomer(user,customerId);long caregiver=number(data.get("caregiverId"));if(caregiver>0)validateCaregiver(caregiver);return db.update("customers",customerId,map("userId",caregiver==0?null:caregiver));});}
  public Object setLevel(Map<String,Object> user,long id,Map<String,Object> data){adminOnly(user);return db.mutate(()->{activeCustomer(user,id);setLevelInternal(id,data.get("levelId"));return db.get("customers",id);});}
  void setLevelInternal(long id,Object value){var c=db.get("customers",id);long level=number(value);if(level>0)validateLevel(level);long old=number(c.get("levelId"));if(old!=level){for(var s:db.findBy("services","customerId",id))if(number(s.get("levelId"))==old&&old>0)db.delete("services",number(s.get("id")));}db.update("customers",id,map("levelId",level==0?null:level));}
  public Object transfer(Map<String,Object> user,long id,Map<String,Object> data){adminOnly(user);return db.mutate(()->{var c=activeCustomer(user,id);require("在住".equals(c.get("status")),"仅在住客户可以调换床位");long oldBed=number(c.get("bedId")),newBed=number(data.get("bedId"));var target=db.get("beds",newBed);require("空闲".equals(target.get("status")),"目标床位已被占用");require(!"外出".equals(db.get("beds",oldBed).get("status")),"客户外出期间不可调床，请先登记回院");
    for(var h:db.findBy("bed_history","customerId",id))if(Boolean.TRUE.equals(h.get("active")))db.update("bed_history",number(h.get("id")),map("active",0,"endDate",LocalDate.now().toString()));
    db.claimBed(newBed);db.releaseBed(oldBed,id);db.update("customers",id,map("bedId",newBed,"roomNo",target.get("roomNo")));
    db.insert("bed_history",map("customerId",id,"bedId",newBed,"startDate",LocalDate.now().toString(),"endDate",c.get("expirationDate"),"bedDetails","调换床位 · "+text(data.get("reason")),"active",1));return db.get("customers",id);
  });}
  void releaseBed(long customerId){releaseBed(customerId,LocalDate.now().toString());}
  void releaseBed(long customerId,String endDate){var c=db.get("customers",customerId);long bed=number(c.get("bedId"));boolean ownsBed=false;for(var h:db.findBy("bed_history","customerId",customerId))if(Boolean.TRUE.equals(h.get("active"))){if(number(h.get("bedId"))==bed)ownsBed=true;db.update("bed_history",number(h.get("id")),map("active",0,"endDate",endDate));}if(bed>0&&ownsBed)db.releaseBed(bed,customerId);}
  public Object history(Map<String,Object> user,long id,Map<String,Object> data,boolean remove){adminOnly(user);return db.mutate(()->{db.lockRow("customers",number(db.get("bed_history",id).get("customerId")));var h=db.get("bed_history",id);if(remove){require(!Boolean.TRUE.equals(h.get("active")),"当前生效的床位记录不能删除");db.delete("bed_history",id);return map("message","已移除历史记录");}date(data.get("endDate"),"结束日期");require(!date(data.get("endDate"),"结束日期").isBefore(date(h.get("startDate"),"开始日期")),"结束日期不可早于开始日期");if(Boolean.TRUE.equals(h.get("active")))db.update("customers",number(h.get("customerId")),map("expirationDate",data.get("endDate")));return db.update("bed_history",id,map("endDate",data.get("endDate")));});}
  public Object purchase(Map<String,Object> user,Map<String,Object> data,boolean batch){adminOnly(user);return db.mutate(()->{long customer=number(data.get("customerId"));activeCustomer(user,customer);if(!batch)return purchaseOne(customer,data);require(data.get("itemIds") instanceof Collection<?>,"请选择护理项目");List<Map<String,Object>> results=new ArrayList<>();for(Object item:(Collection<?>)data.get("itemIds")){Map<String,Object> m=new LinkedHashMap<>(data);m.put("itemId",item);results.add(purchaseOne(customer,m));}require(!results.isEmpty(),"请选择至少一个护理项目");return results;});}
  Map<String,Object> purchaseOne(long customer,Map<String,Object> m){long item=number(m.get("itemId"));var project=db.get("care_items",item);require("启用".equals(project.get("status")),"该护理项目已停用");positive(m.get("nurseNumber"),"购买数量");dates(m,"buyTime","maturityTime");require(!date(m.get("maturityTime"),"到期日期").isBefore(LocalDate.now()),"到期日期不能早于今天");if(db.findBy("services","customerId",customer).stream().anyMatch(s->number(s.get("itemId"))==item))throw new ApiException(409,"已购买该项目，请使用续费功能");
    long level=number(m.get("levelId"));if(level>0){require(number(db.get("customers",customer).get("levelId"))==level,"级别与客户护理级别不一致");require(db.all("level_items").stream().anyMatch(l->number(l.get("levelId"))==level&&number(l.get("itemId"))==item),"项目不属于该护理级别");}
    return db.insert("services",map("customerId",customer,"itemId",item,"levelId",level==0?null:level,"nurseNumber",number(m.get("nurseNumber")),"buyTime",m.get("buyTime"),"maturityTime",m.get("maturityTime")));
  }
  public Object renew(Map<String,Object> user,long id,Map<String,Object> data){adminOnly(user);return db.mutate(()->{activeCustomer(user,number(db.get("services",id).get("customerId")));db.lockRow("services",id);var s=db.get("services",id);positive(data.get("nurseNumber"),"新增数量");LocalDate end=date(data.get("maturityTime"),"到期日期");require(!end.isBefore(LocalDate.now()),"到期日期不可早于今天");require(!end.isBefore(date(s.get("maturityTime"),"原到期日期")),"续费不能缩短原有效期");long remaining;try{remaining=Math.addExact(number(s.get("nurseNumber")),number(data.get("nurseNumber")));}catch(ArithmeticException e){throw new ApiException(400,"续费数量超出范围");}return db.update("services",id,map("nurseNumber",remaining,"maturityTime",end.toString()));});}
  public Object removeService(Map<String,Object> user,long id){adminOnly(user);return db.mutate(()->{long customer=number(db.get("services",id).get("customerId"));db.lockRow("customers",customer);db.delete("services",id);return map("message","已移除服务");});}
  public Object care(Map<String,Object> user,Map<String,Object> data){return db.mutate(()->{long customer=number(data.get("customerId"));var c=activeCustomer(user,customer);require("在住".equals(c.get("status")),"仅在住客户可执行日常护理");var bed=db.get("beds",number(c.get("bedId")));require(!"外出".equals(bed.get("status")),"客户外出期间不可录入护理");long item=number(data.get("itemId"));Map<String,Object> service;
    if(number(data.get("serviceId"))>0){service=db.get("services",number(data.get("serviceId")));if(item==0)item=number(service.get("itemId"));}
    else{long finalItem=item;service=db.findBy("services","customerId",customer).stream().filter(s->number(s.get("itemId"))==finalItem).findFirst().orElseThrow(()->new ApiException(400,"该客户尚未购买此护理服务"));}
    require(number(service.get("customerId"))==customer&&number(service.get("itemId"))==item,"护理服务与客户、项目不匹配");require("启用".equals(db.get("care_items",item).get("status")),"护理项目已停用");positive(data.get("nursingCount"),"护理数量");require(number(data.get("nursingCount"))<=number(service.get("nurseNumber")),"服务剩余数量不足，请先续费");required(data,"nursingTime","nursingContent");LocalDateTime time;try{time=LocalDateTime.parse(text(data.get("nursingTime")));}catch(DateTimeParseException e){throw new ApiException(400,"护理时间格式不正确");}require(!time.isAfter(LocalDateTime.now().plusMinutes(5)),"护理时间不能在未来");LocalDate careDay=time.toLocalDate();require(!date(service.get("maturityTime"),"服务到期日").isBefore(LocalDate.now()),"护理服务已到期，请先续费");require(!careDay.isBefore(date(service.get("buyTime"),"服务购买日"))&&!careDay.isAfter(date(service.get("maturityTime"),"服务到期日")),"护理时间不在服务有效期内");
    db.consumeService(number(service.get("id")),customer,item,number(data.get("nursingCount")),careDay);return db.insert("care_records",map("customerId",customer,"itemId",item,"serviceId",service.get("id"),"nursingTime",time.toString(),"nursingContent",data.get("nursingContent"),"nursingCount",number(data.get("nursingCount")),"userId",user.get("id")));
  });}
  public Object removeCare(Map<String,Object> user,long id){adminOnly(user);return db.mutate(()->{db.delete("care_records",id);return map("message","已删除记录，已消耗服务余量保持不变");});}
  static String retreatType(Object v){return switch(text(v)){case "0"->"正常退住";case "1"->"死亡退住";case "2"->"保留床位";default->text(v);};}
  public Object apply(Map<String,Object> user,String type,Map<String,Object> input){return db.mutate(()->{Map<String,Object> m=new LinkedHashMap<>(input);long customer=number(m.get("customerId"));var c=activeCustomer(user,customer);require("在住".equals(c.get("status")),"仅在住客户可提交申请");require(db.findBy(type,"customerId",customer).stream().noneMatch(r->number(r.get("auditStatus"))==0),"客户已有待审批申请");
    if(type.equals("outings")){required(m,"outgoingReason","outgoingTime","expectedReturnTime","escorted","relation","escortedTel");LocalDateTime outgoing=dateTime(m.get("outgoingTime"),"外出时间"),expected=dateTime(m.get("expectedReturnTime"),"预计回院时间");require(!expected.isBefore(outgoing),"预计回院时间不能早于外出时间");m.put("outgoingTime",outgoing.toString());m.put("expectedReturnTime",expected.toString());require(db.all("outings").stream().noneMatch(r->number(r.get("customerId"))==customer&&number(r.get("auditStatus"))==1&&text(r.get("actualReturnTime")).isEmpty()),"客户仍在外出中，请先登记回院");m.put("actualReturnTime",null);}
    else{required(m,"retreatTime","retreatType","retreatReason");date(m.get("retreatTime"),"退住日期");require(!date(m.get("retreatTime"),"退住日期").isBefore(date(c.get("checkinDate"),"入住日期")),"退住日期不能早于入住日期");m.put("retreatType",retreatType(m.get("retreatType")));oneOf(m.get("retreatType"),"退住类型","正常退住","死亡退住","保留床位");}
    m.put("auditStatus",0);m.put("auditPerson",null);m.put("auditTime",null);m.put("createdBy",user.get("id"));return db.insert(type,m);
  });}
  public Object approve(Map<String,Object> user,String type,long id,Map<String,Object> data) {
    adminOnly(user);
    return db.mutate(()->{
      long customer=number(db.get(type,id).get("customerId"));
      db.lockRow("customers",customer);
      var application=db.get(type,id); // Re-read after the customer lock, not the pre-lock snapshot.
      require(number(application.get("auditStatus"))==0,"该申请已审批，不能重复操作");
      require(data.get("approved") instanceof Boolean,"approved必须是布尔值");
      boolean approved=Boolean.TRUE.equals(data.get("approved"));
      var c=db.get("customers",customer);long bed=number(c.get("bedId"));
      Map<String,Object> patch=map("auditStatus",approved?1:2,"auditPerson",user.get("nickname"),"auditTime",LocalDate.now().toString(),"remarks",data.containsKey("remark")?data.get("remark"):application.get("remarks"));
      // Compare-and-set prevents a repeated decision even if another application instance is running.
      db.decideApplication(type,id,patch);
      if(approved) {
        require("在住".equals(c.get("status")),"客户已不在住，无法批准此申请");
        if(type.equals("outings")) {
          require("有人".equals(db.get("beds",bed).get("status")),"客户已外出");
          db.changeOccupiedBedStatus(bed,customer,"有人","外出");
        } else if("保留床位".equals(application.get("retreatType"))) {
          String previous=text(db.get("beds",bed).get("status"));
          require(Set.of("有人","外出").contains(previous),"床位状态不一致");
          db.changeOccupiedBedStatus(bed,customer,previous,"有人");
          db.update("customers",customer,map("status","保留床位"));
        } else {
          releaseBed(customer,text(application.get("retreatTime")));
          db.update("customers",customer,map("status","退住"));
        }
      }
      return db.get(type,id);
    });
  }
  public Object withdraw(Map<String,Object> user,String type,long id){return db.mutate(()->{long customer=number(db.get(type,id).get("customerId"));db.lockRow("customers",customer);var row=db.get(type,id);scopeCustomer(user,customer);require(number(row.get("auditStatus"))==0,"只有待审批申请可以撤回");if(!admin(user)&&number(row.get("createdBy"))!=number(user.get("id")))throw new ApiException(403,"仅可撤回本人提交的申请");db.delete(type,id);return map("message","申请已撤回");});}
  public Object returnHome(Map<String,Object> user,long id,Map<String,Object> data){return db.mutate(()->{long customer=number(db.get("outings",id).get("customerId"));var c=activeCustomer(user,customer);var row=db.get("outings",id);require(number(row.get("auditStatus"))==1,"仅已批准的外出可登记回院");require(text(row.get("actualReturnTime")).isEmpty(),"该申请已登记回院");String actual=text(data.get("actualReturnTime"));if(actual.isBlank())actual=LocalDateTime.now().withSecond(0).withNano(0).toString();LocalDateTime time=dateTime(actual,"实际回院时间");require(!time.isBefore(dateTime(row.get("outgoingTime"),"外出时间")),"实际回院时间不能早于外出时间");require(!time.isAfter(LocalDateTime.now()),"实际回院时间不能在未来");db.changeOccupiedBedStatus(number(c.get("bedId")),customer,"外出","有人");return db.update("outings",id,map("actualReturnTime",time.toString()));});}
}
