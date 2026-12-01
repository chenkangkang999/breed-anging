package com.neuedu.eldercare;

import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.context.annotation.Bean;
import java.util.Map;
import static com.neuedu.eldercare.Database.map;

@RestController
@RequestMapping("/api")
public class ApiController {
  final EldercareService service;
  ApiController(EldercareService service){this.service=service;}
  @Bean WebMvcConfigurer webConfiguration(){return new WebMvcConfigurer(){@Override public void addCorsMappings(CorsRegistry registry){registry.addMapping("/api/**").allowedOriginPatterns("http://localhost:*","http://127.0.0.1:*").allowedMethods("GET","POST","PUT","DELETE","OPTIONS").allowedHeaders("Authorization","Content-Type");}};}
  @GetMapping("/health") Object health(){return map("status","ok");}
  @PostMapping("/auth/login") Object login(@RequestBody Map<String,Object> body){return service.login(body);}
  @GetMapping("/auth/me") Object me(@RequestHeader(value="Authorization",required=false)String auth){return service.safeUser(service.current(auth));}
  @PostMapping("/auth/logout") Object logout(@RequestHeader(value="Authorization",required=false)String auth){service.logout(auth);return map("message","已退出登录");}
  @GetMapping("/state") Object state(@RequestHeader(value="Authorization",required=false)String auth){return service.state(service.current(auth));}
  @PostMapping("/{resource}") Object create(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@RequestBody Map<String,Object> body){return service.create(service.current(auth),resource,body);}
  @PutMapping("/{resource}/{id}") Object update(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@PathVariable long id,@RequestBody Map<String,Object> body){return service.update(service.current(auth),resource,id,body);}
  @DeleteMapping("/{resource}/{id}") Object delete(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable String resource,@PathVariable long id){return service.delete(service.current(auth),resource,id);}
  @PostMapping("/customers/{id}/transfer") Object transfer(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.transfer(service.current(auth),id,body);}
  @PostMapping("/customers/{id}/assign") Object assign(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.assign(service.current(auth),id,body);}
  @PostMapping("/customers/{id}/level") Object level(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.setLevel(service.current(auth),id,body);}
  @PutMapping("/bed-history/{id}") Object history(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.history(service.current(auth),id,body,false);}
  @DeleteMapping("/bed-history/{id}") Object removeHistory(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return service.history(service.current(auth),id,Map.of(),true);}
  @PostMapping("/services") Object purchase(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return service.purchase(service.current(auth),body,false);}
  @PostMapping("/services/batch") Object batch(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return service.purchase(service.current(auth),body,true);}
  @PostMapping("/services/{id}/renew") Object renew(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.renew(service.current(auth),id,body);}
  @DeleteMapping("/services/{id}") Object removeService(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return service.removeService(service.current(auth),id);}
  @PostMapping("/care-records") Object care(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return service.care(service.current(auth),body);}
  @DeleteMapping("/care-records/{id}") Object removeCare(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return service.removeCare(service.current(auth),id);}
  @PostMapping("/outings") Object outing(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return service.apply(service.current(auth),"outings",body);}
  @PostMapping("/checkouts") Object checkout(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Map<String,Object> body){return service.apply(service.current(auth),"checkouts",body);}
  @PostMapping("/outings/{id}/approve") Object approveOuting(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.approve(service.current(auth),"outings",id,body);}
  @PostMapping("/checkouts/{id}/approve") Object approveCheckout(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Map<String,Object> body){return service.approve(service.current(auth),"checkouts",id,body);}
  @DeleteMapping("/outings/{id}") Object withdrawOuting(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return service.withdraw(service.current(auth),"outings",id);}
  @DeleteMapping("/checkouts/{id}") Object withdrawCheckout(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id){return service.withdraw(service.current(auth),"checkouts",id);}
  @PostMapping("/outings/{id}/return") Object returnHome(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody(required=false) Map<String,Object> body){return service.returnHome(service.current(auth),id,body==null?Map.of():body);}
  @ExceptionHandler(ApiException.class) ResponseEntity<?> business(ApiException e){return ResponseEntity.status(e.status).body(map("message",e.getMessage()));}
  @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class}) ResponseEntity<?> badRequest(Exception e){return ResponseEntity.badRequest().body(map("message","请求参数格式不正确"));}
  @ExceptionHandler(DataAccessException.class) ResponseEntity<?> database(DataAccessException e){return ResponseEntity.status(409).body(map("message","数据发生冲突或输入超出字段限制，请刷新后重试"));}
}
