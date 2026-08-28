package com.repotrack.app;

import android.content.Context;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.MessageDigest;
import java.util.*;

public class FirebaseSync {
    public interface Callback { void onReady(JSONArray cloudData); void onError(Exception e); }
    public interface SimpleCallback { void ok(); void error(Exception e); }

    private static final String DATABASE_URL = "https://repotrack-17082-default-rtdb.firebaseio.com";
    private final DatabaseReference cases;

    public FirebaseSync(Context context) {
        cases = FirebaseDatabase.getInstance(DATABASE_URL).getReference("cases");
    }

    /**
     * Excel-backed local data is the canonical case list. Existing cloud data is
     * merged only for tracking fields, then stale/duplicate cloud children are
     * removed. This prevents old imports from inflating the count.
     */
    public void start(JSONArray localData, Callback callback) {
        cases.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(DataSnapshot snapshot) {
                try {
                    Map<String, JSONObject> cloudById = new HashMap<>();
                    for (DataSnapshot child : snapshot.getChildren()) {
                        JSONObject obj = snapshotChild(child);
                        if (obj != null) {
                            String id = child.getKey();
                            if (id != null) cloudById.put(id, obj);
                        }
                    }

                    JSONArray merged = new JSONArray();
                    Map<String, Object> desired = new LinkedHashMap<>();

                    for (int i = 0; i < localData.length(); i++) {
                        JSONObject base = localData.optJSONObject(i);
                        if (base == null) continue;
                        String id = documentId(base);
                        JSONObject result = cloneObject(base);
                        JSONObject cloud = cloudById.get(id);
                        if (cloud != null) mergeTracking(result, cloud);
                        result.put("_docId", id);
                        merged.put(result);
                        desired.put(id, toMap(result));
                    }

                    // First write canonical records in chunks.
                    writeDesired(desired, cloudById.keySet(), new SimpleCallback() {
                        @Override public void ok() { callback.onReady(merged); }
                        @Override public void error(Exception e) { callback.onError(e); }
                    });
                } catch (Exception e) {
                    callback.onError(e);
                }
            }

            @Override public void onCancelled(DatabaseError error) {
                callback.onError(error.toException());
            }
        });
    }

    public ValueEventListener listen(Callback callback) {
        ValueEventListener listener = new ValueEventListener() {
            @Override public void onDataChange(DataSnapshot snapshot) {
                if (snapshot != null) callback.onReady(toJsonArray(snapshot));
            }
            @Override public void onCancelled(DatabaseError error) { callback.onError(error.toException()); }
        };
        cases.addValueEventListener(listener);
        return listener;
    }

    public void removeListener(ValueEventListener listener) {
        if (listener != null) cases.removeEventListener(listener);
    }

    public void upsertCase(JSONObject obj) {
        if (obj == null) return;
        String id = documentId(obj);
        Map<String, Object> map = toMap(obj);
        map.put("_docId", id);
        cases.child(id).updateChildren(map);
    }

    public void uploadAll(JSONArray data, SimpleCallback callback) {
        if (data == null || data.length() == 0) { callback.ok(); return; }
        Map<String,Object> desired = new LinkedHashMap<>();
        for (int i=0;i<data.length();i++) {
            JSONObject obj=data.optJSONObject(i);
            if (obj==null) continue;
            String id=documentId(obj);
            Map<String,Object> map=toMap(obj); map.put("_docId",id);
            desired.put(id,map);
        }
        writeDesired(desired, Collections.emptySet(), callback);
    }

    private void writeDesired(Map<String,Object> desired, Set<String> oldIds, SimpleCallback callback) {
        List<Map<String,Object>> chunks=new ArrayList<>();
        Map<String,Object> current=new LinkedHashMap<>();
        for (Map.Entry<String,Object> e:desired.entrySet()) {
            current.put(e.getKey(), e.getValue());
            if (current.size()>=200) { chunks.add(current); current=new LinkedHashMap<>(); }
        }
        if (!current.isEmpty()) chunks.add(current);

        // Delete cloud children that are not in the canonical dataset.
        Map<String,Object> deletes=new LinkedHashMap<>();
        for (String old: oldIds) if (!desired.containsKey(old)) deletes.put(old,null);
        if (!deletes.isEmpty()) {
            Map<String,Object> chunk=new LinkedHashMap<>();
            for (Map.Entry<String,Object> e:deletes.entrySet()) {
                chunk.put(e.getKey(), null);
                if (chunk.size()>=200) { chunks.add(chunk); chunk=new LinkedHashMap<>(); }
            }
            if (!chunk.isEmpty()) chunks.add(chunk);
        }
        commitChunks(chunks,0,callback);
    }

    private void commitChunks(List<Map<String,Object>> chunks,int index,SimpleCallback callback) {
        if(index>=chunks.size()){ callback.ok(); return; }
        cases.updateChildren(chunks.get(index))
                .addOnSuccessListener(v->commitChunks(chunks,index+1,callback))
                .addOnFailureListener(callback::error);
    }

    private static void mergeTracking(JSONObject target, JSONObject cloud) throws Exception {
        String[] keys={"status","location","repoDate","lastFollow","nextFollow","remarks","assignedTo","updatedBy","updatedAt","visitPhotos","callHistory","bucketStatus","paymentStatus","paymentStatusSource","paymentStatusUpdatedAt","paymentStatusUpdatedBy"};
        for(String key:keys){
            Object v=cloud.opt(key);
            if(v!=null && v!=JSONObject.NULL){
                if(v instanceof JSONArray) target.put(key,v);
                else if(!String.valueOf(v).trim().isEmpty()) target.put(key,v);
            }
        }
    }

    private static JSONObject snapshotChild(DataSnapshot child) {
        try {
            Object value=child.getValue();
            if(value instanceof Map) return new JSONObject((Map<?,?>)value);
        } catch(Exception ignored){}
        return null;
    }

    private static JSONArray toJsonArray(DataSnapshot snapshot) {
        JSONArray out=new JSONArray();
        for(DataSnapshot child:snapshot.getChildren()){
            JSONObject obj=snapshotChild(child);
            if(obj!=null) out.put(obj);
        }
        return out;
    }

    private static JSONObject cloneObject(JSONObject source) {
        JSONObject o=new JSONObject();
        if(source==null) return o;
        try{
            java.util.Iterator<String> it=source.keys();
            while(it.hasNext()){ String k=it.next(); o.put(k,source.opt(k)); }
        }catch(Exception ignored){}
        return o;
    }

    private static String documentId(JSONObject obj) {
        String reg=safe(obj,"reg"), loan=safe(obj,"loan");
        String seed=reg+"|"+loan;
        if(seed.equals("|")) seed=safe(obj,"id");
        if(seed.isEmpty()) seed="case-"+System.nanoTime();
        return sha256(seed);
    }

    private static String safe(JSONObject obj,String key){
        Object value=obj==null?null:obj.opt(key);
        return value==null||value==JSONObject.NULL?"":String.valueOf(value).trim();
    }

    private static Map<String,Object> toMap(JSONObject obj){
        Map<String,Object> map=new HashMap<>();
        java.util.Iterator<String> keys=obj.keys();
        while(keys.hasNext()){
            String key=keys.next();
            Object value=obj.opt(key);
            Object converted=convert(value);
            if(converted!=null) map.put(key,converted);
        }
        return map;
    }

    private static Object convert(Object value){
        if(value==null||value==JSONObject.NULL)return null;
        if(value instanceof JSONObject)return toMap((JSONObject)value);
        if(value instanceof JSONArray){
            JSONArray a=(JSONArray)value; List<Object> list=new ArrayList<>();
            for(int i=0;i<a.length();i++)list.add(convert(a.opt(i)));
            return list;
        }
        if(value instanceof Number||value instanceof Boolean||value instanceof String)return value;
        return String.valueOf(value);
    }

    private static String sha256(String input){
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            byte[] bytes=digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb=new StringBuilder();
            for(byte b:bytes)sb.append(String.format(Locale.ROOT,"%02x",b));
            return sb.toString();
        }catch(Exception e){return Integer.toHexString(input.hashCode());}
    }
}
