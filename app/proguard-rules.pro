# ---------------------------------------------------------------------------
# Gson 反射绑定：B 站接口的 DTO 全部靠字段名反序列化（GsonConverterFactory），
# 字段被 R8 改名后 release 版会静默拿到 0 / null（debug 完全看不出来）。
# 因此 data.bili 下的模型必须保留字段名。
# ---------------------------------------------------------------------------
-keep class com.smalljelly.melob.data.bili.** { <fields>; }
-keepclassmembers class com.smalljelly.melob.data.bili.** {
    <fields>;
    <init>(...);
}
# Retrofit 接口方法上的注解与泛型签名
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# ---------------------------------------------------------------------------
# 背屏投送：Shizuku UserService 运行在壳进程，通过反射按类名/方法名加载，
# AIDL Stub 与 UserService 构造器必须保留原名。
# ---------------------------------------------------------------------------
-keep class com.smalljelly.melob.rear.RearDisplayUserService { *; }
-keep class com.smalljelly.melob.rear.IRearDisplayService { *; }
-keep class com.smalljelly.melob.rear.IRearDisplayService$Stub { *; }
-keep class com.smalljelly.melob.rear.IRearDisplayService$Stub$Proxy { *; }
-keep class rikka.shizuku.** { *; }

# ---------------------------------------------------------------------------
# 崩溃可定位：保留行号，同时把源文件名归一化（配合 -repackageclasses）
# ---------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
