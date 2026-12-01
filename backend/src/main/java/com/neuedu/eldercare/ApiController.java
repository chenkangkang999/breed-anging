package com.neuedu.eldercare;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.context.annotation.Bean;
import java.util.Map;
import java.util.function.Function;
import static com.neuedu.eldercare.Database.map;

@RestController
@RequestMapping("/api")
public class ApiController {
  private final EldercareService service;
  private final CareRecordsQuery careRecords;
  private final LoginRateLimiter loginRateLimiter;
  private final DemoAccounts demoAccounts;
  private final MutationAudit audit;

  ApiController(EldercareService service, CareRecordsQuery careRecords, LoginRateLimiter loginRateLimiter,
                DemoAccounts demoAccounts, MutationAudit audit) {
    this.service = service;
    this.careRecords = careRecords;
    this.loginRateLimiter = loginRateLimiter;
    this.demoAccounts = demoAccounts;
    this.audit = audit;
  }

  @Bean WebMvcConfigurer webConfiguration(){return new WebMvcConfigurer(){@Override public void addCorsMappings(CorsRegistry registry){registry.addMapping("/api/**").allowedOriginPatterns("http://localhost:*","http://127.0.0.1:*").allowedMethods("GET","POST","PUT","DELETE","OPTIONS").allowedHeaders("Authorization","Content-Type");}};}
  @GetMapping("/health") Object health(){return map("status","ok");}
  @PostMapping("/auth/login")
  Object login(@RequestBody Map<String,Object> body, HttpServletRequest request) {
    return loginRateLimiter.authenticate(request.getRemoteAddr(), () -> service.login(body));
  }

  @GetMapping("/auth/demo")
  ResponseEntity<?> demo() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(demoAccounts.configuration());
  }

  @GetMapping("/auth/me") Object me(@RequestHeader(value="Authorization",required=false)String auth){return service.safeUser(service.current(auth));}
  @PostMapping("/auth/logout") Object logout(@RequestHeader(value="Authorization",required=false)String auth){service.logout(auth);return map("message","已退出登录");}
  @GetMapping("/state")
  Object state(@RequestHeader(value="Authorization", required=false) String auth,
               @RequestParam(defaultValue="true") boolean includeCareRecords) {
    return service.state(service.current(auth), includeCareRecords);
  }

  @GetMapping("/care-records")
  Object careRecords(@RequestHeader(value="Authorization", required=false) String auth,
                     @RequestParam(defaultValue="") String q,
                     @RequestParam(required=false) Long customerId,
                     @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="8") int size,
                     @RequestParam(defaultValue="false") boolean export) {
    return careRecords.search(service.current(auth), q, customerId, page, size, export);
  }

  @GetMapping("/audit")
  Object audit(@RequestHeader(value="Authorization", required=false) String auth,
               @RequestParam(defaultValue="" + MutationAudit.DEFAULT_LIMIT) int limit) {
    return audit.recent(service.current(auth), limit);
  }

  private Object mutate(String auth, String action, String resource, Function<Map<String,Object>,Object> operation) {
    return audit.write(() -> service.current(auth), action, resource, operation);
  }

  @PostMapping("/{resource}") Object create(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@RequestBody Map<String,Object> body){return mutate(auth, "CREATE", resource, user -> service.create(user,resource,body));}
  @PutMapping("/{resource}/{id}") Object update(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "UPDATE", resource, user -> service.update(user,resource,id,body));}
  @DeleteMapping("/{resource}/{id}") Object delete(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@PathVariable long id){return mutate(auth, "DELETE", resource, user -> service.delete(user,resource,id));}
  @PostMapping("/customers/{id}/transfer") Object transfer(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "TRANSFER", "customers", user -> service.transfer(user,id,body));}
  @PostMapping("/customers/{id}/assign") Object assign(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "ASSIGN", "customers", user -> service.assign(user,id,body));}
  @PostMapping("/customers/{id}/level") Object level(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "SET_LEVEL", "customers", user -> service.setLevel(user,id,body));}
  @PutMapping("/bed-history/{id}") Object history(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "UPDATE", "bed-history", user -> service.history(user,id,body,false));}
  @DeleteMapping("/bed-history/{id}") Object removeHistory(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return mutate(auth, "DELETE", "bed-history", user -> service.history(user,id,Map.of(),true));}
  @PostMapping("/services") Object purchase(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return mutate(auth, "PURCHASE", "services", user -> service.purchase(user,body,false));}
  @PostMapping("/services/batch") Object batch(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return mutate(auth, "PURCHASE_BATCH", "services", user -> service.purchase(user,body,true));}
  @PostMapping("/services/{id}/renew") Object renew(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "RENEW", "services", user -> service.renew(user,id,body));}
  @DeleteMapping("/services/{id}") Object removeService(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return mutate(auth, "DELETE", "services", user -> service.removeService(user,id));}
  @PostMapping("/care-records") Object care(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return mutate(auth, "CREATE", "care-records", user -> service.care(user,body));}
  @DeleteMapping("/care-records/{id}") Object removeCare(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return mutate(auth, "DELETE", "care-records", user -> service.removeCare(user,id));}
  @PostMapping("/outings") Object outing(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return mutate(auth, "APPLY", "outings", user -> service.apply(user,"outings",body));}
  @PostMapping("/checkouts") Object checkout(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return mutate(auth, "APPLY", "checkouts", user -> service.apply(user,"checkouts",body));}
  @PostMapping("/outings/{id}/approve") Object approveOuting(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "REVIEW", "outings", user -> service.approve(user,"outings",id,body));}
  @PostMapping("/checkouts/{id}/approve") Object approveCheckout(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return mutate(auth, "REVIEW", "checkouts", user -> service.approve(user,"checkouts",id,body));}
  @DeleteMapping("/outings/{id}") Object withdrawOuting(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return mutate(auth, "WITHDRAW", "outings", user -> service.withdraw(user,"outings",id));}
  @DeleteMapping("/checkouts/{id}") Object withdrawCheckout(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return mutate(auth, "WITHDRAW", "checkouts", user -> service.withdraw(user,"checkouts",id));}
  @PostMapping("/outings/{id}/return") Object returnHome(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody(required=false) Map<String,Object> body){return mutate(auth, "RETURN", "outings", user -> service.returnHome(user,id,body==null?Map.of():body));}
  @ExceptionHandler(ApiException.class) ResponseEntity<?> business(ApiException e){return ResponseEntity.status(e.status).body(map("message",e.getMessage()));}
  @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class}) ResponseEntity<?> badRequest(Exception e){return ResponseEntity.badRequest().body(map("message","请求参数格式不正确"));}
  @ExceptionHandler(DataAccessException.class) ResponseEntity<?> database(DataAccessException e){return ResponseEntity.status(409).body(map("message","数据发生冲突或输入超出字段限制，请刷新后重试"));}
}
