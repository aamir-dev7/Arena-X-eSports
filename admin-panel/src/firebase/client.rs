use std::collections::HashMap;
use std::sync::Arc;
use parking_lot::RwLock;
use reqwest::Client;
use serde_json::{json, Map, Value};

use crate::config::{firebase_api_key, firebase_project_id};

#[derive(Clone)]
pub struct FirestoreClient {
    http: Client,
    project_id: String,
    api_key: String,
    gcp: Option<std::sync::Arc<crate::gcp_auth::GcpAuth>>,
    cache: Arc<RwLock<HashMap<String, HashMap<String, Value>>>>,
}

impl FirestoreClient {
    pub fn new() -> Self {
        let http = Client::builder()
            .timeout(std::time::Duration::from_secs(8))
            .build()
            .unwrap_or_default();

        let sa_path = std::path::Path::new(crate::config::SERVICE_ACCOUNT_FILE);
        let gcp = if sa_path.exists() {
            crate::gcp_auth::GcpAuth::from_file(sa_path)
        } else {
            crate::gcp_auth::GcpAuth::from_env()
        }
        .map(std::sync::Arc::new);
        match &gcp {
            Some(_) => println!("🔐 [Auth] SERVICE ACCOUNT MODE — Firestore calls authenticated."),
            None => println!(
                "⚠️  [Auth] WEB-KEY MODE — place '{}' in this directory for service-account auth.",
                crate::config::SERVICE_ACCOUNT_FILE
            ),
        }

        let client = Self {
            http,
            project_id: firebase_project_id().to_string(),
            api_key: firebase_api_key().to_string(),
            gcp,
            cache: Arc::new(RwLock::new(HashMap::new())),
        };

        client.load_cache_from_disk();

        let bg_client = client.clone();
        tokio::spawn(async move {
            loop {
                bg_client.sync_collections_from_cloud().await;
                tokio::time::sleep(tokio::time::Duration::from_secs(10)).await;
            }
        });

        client
    }

    fn base_url(&self) -> String {
        format!(
            "https://firestore.googleapis.com/v1/projects/{}/databases/(default)/documents",
            self.project_id
        )
    }

    /// Credential query fragment for document URLs. With service-account auth
    /// the credential travels in the Authorization header instead.
    fn cred_qs(&self, first: bool) -> String {
        match &self.gcp {
            Some(_) => String::new(),
            None => format!("{}key={}", if first { "?" } else { "&" }, self.api_key),
        }
    }

    fn join_qs(&self, first: bool, extra: &str) -> String {
        match &self.gcp {
            Some(_) => format!("?{}", extra),
            None => format!("{}{}", if first { "?" } else { "&" }, extra),
        }
    }

    fn doc_url(&self, collection: &str, doc_id: &str) -> String {
        format!("{}/{}/{}{}", self.base_url(), collection, doc_id, self.cred_qs(true))
    }

    async fn auth_headers(&self, headers: &mut reqwest::header::HeaderMap) {
        if let Some(gcp) = &self.gcp {
            if let Ok(token) = gcp.bearer_token().await {
                if let Ok(v) = reqwest::header::HeaderValue::from_str(&format!("Bearer {token}")) {
                    headers.insert(reqwest::header::AUTHORIZATION, v);
                }
            }
        }
    }

    /// Bearer token for Identity Toolkit admin endpoints (accounts:update /
    /// accounts:delete), which reject the plain web API key. Returns None in
    /// web-key mode, where no admin privileges are available.
    pub async fn identity_bearer(&self) -> Option<String> {
        let gcp = self.gcp.as_ref()?;
        match gcp.bearer_token().await {
            Ok(token) => Some(token),
            Err(e) => {
                eprintln!("⚠️ [Auth] Could not obtain Identity Toolkit bearer token: {e}");
                None
            }
        }
    }

    // Realtime Zero-Latency Data Access (Sub-millisecond)

    pub async fn list_collection(&self, collection: &str) -> Vec<Value> {
        let cache = self.cache.read();
        if let Some(col) = cache.get(collection) {
            col.values().cloned().collect()
        } else {
            Vec::new()
        }
    }

    pub async fn get_document(&self, collection: &str, doc_id: &str) -> Option<Value> {
        let cache = self.cache.read();
        cache.get(collection).and_then(|c| c.get(doc_id)).cloned()
    }

    pub async fn write_document(&self, collection: &str, doc_id: &str, data: &Value) -> Result<(), String> {
        let obj = match data.as_object() {
            Some(o) => o,
            None => return Err(format!("write_document expects an object for {collection}/{doc_id}")),
        };

        // 1. Await the real cloud write so callers can never report success
        //    for a document that was not actually persisted.
        let url = self.doc_url(collection, doc_id);
        let firestore_payload = Self::json_to_firestore_fields(obj);
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .patch(&url)
            .headers(headers)
            .json(&firestore_payload)
            .send()
            .await
            .map_err(|e| format!("firestore write {collection}/{doc_id} failed: {e}"))?;
        if !res.status().is_success() {
            let status = res.status();
            let body = res.text().await.unwrap_or_default();
            return Err(format!("firestore write {collection}/{doc_id} failed ({status}): {body}"));
        }

        // 2. Only mirror into the local cache after the cloud accepted the write.
        {
            let mut cache = self.cache.write();
            let col = cache.entry(collection.to_string()).or_default();
            col.insert(doc_id.to_string(), data.clone());
            self.save_cache_to_disk_locked(&cache);
        }

        Ok(())
    }

    pub async fn update_document_fields(&self, collection: &str, doc_id: &str, updates: &Map<String, Value>) -> Result<(), String> {
        if updates.is_empty() {
            return Ok(());
        }

        // 1. Await the real cloud write first.
        let mut mask_extra = String::new();
        for (k, _) in updates {
            mask_extra.push_str(&format!("updateMask.fieldPaths={}&", k));
        }
        mask_extra.pop();

        // doc_url() may already carry "?key=..." in API-key mode, so pick the
        // right separator instead of blindly adding another "?" (which produced
        // an invalid URL and silently dropped every update).
        let mut url = self.doc_url(collection, doc_id);
        url.push(if url.contains('?') { '&' } else { '?' });
        url.push_str(&mask_extra);

        let firestore_payload = Self::json_to_firestore_fields(updates);
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .patch(&url)
            .headers(headers)
            .json(&firestore_payload)
            .send()
            .await
            .map_err(|e| format!("firestore update {collection}/{doc_id} failed: {e}"))?;
        if !res.status().is_success() {
            let status = res.status();
            let body = res.text().await.unwrap_or_default();
            return Err(format!("firestore update {collection}/{doc_id} failed ({status}): {body}"));
        }

        // 2. Mirror into the cache only after success.
        {
            let mut cache = self.cache.write();
            let col = cache.entry(collection.to_string()).or_default();
            let doc = col.entry(doc_id.to_string()).or_insert_with(|| json!({ "id": doc_id }));
            if let Some(obj) = doc.as_object_mut() {
                for (k, v) in updates {
                    obj.insert(k.clone(), v.clone());
                }
            }
            self.save_cache_to_disk_locked(&cache);
        }

        Ok(())
    }

    pub async fn delete_document(&self, collection: &str, doc_id: &str) -> Result<(), String> {
        let url = self.doc_url(collection, doc_id);
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .delete(&url)
            .headers(headers)
            .send()
            .await
            .map_err(|e| format!("firestore delete {collection}/{doc_id} failed: {e}"))?;
        if !res.status().is_success() {
            let status = res.status();
            let body = res.text().await.unwrap_or_default();
            return Err(format!("firestore delete {collection}/{doc_id} failed ({status}): {body}"));
        }

        {
            let mut cache = self.cache.write();
            if let Some(col) = cache.get_mut(collection) {
                col.remove(doc_id);
                self.save_cache_to_disk_locked(&cache);
            }
        }
        println!("☁️ [Firestore Sync] Deleted {}/{}", collection, doc_id);

        Ok(())
    }

    // SYNCHRONOUS Cloud Operations (server-authoritative wallet paths).
    // These await the real cloud result so money decisions are never made
    // against a stale cache.

    /// Fetch a document LIVE from Firestore (bypasses the 10s cache) together
    /// with its updateTime, so money paths can send an optimistic-concurrency
    /// precondition and never overwrite a concurrent change.
    pub async fn fetch_cloud_doc_meta(
        &self,
        collection: &str,
        doc_id: &str,
    ) -> Option<(Value, Option<String>)> {
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .get(self.doc_url(collection, doc_id))
            .headers(headers)
            .send()
            .await
            .ok()?;
        if !res.status().is_success() {
            return None;
        }
        let body: Value = res.json().await.ok()?;
        let update_time = body
            .get("updateTime")
            .and_then(|v| v.as_str())
            .map(|s| s.to_string());
        let parsed = Self::firestore_doc_to_json(&body);
        // Refresh the local cache with the live value
        {
            let mut cache = self.cache.write();
            cache
                .entry(collection.to_string())
                .or_default()
                .insert(doc_id.to_string(), parsed.clone());
        }
        Some((parsed, update_time))
    }

    /// Fetch a document LIVE from Firestore (bypasses the 10s cache).
    pub async fn fetch_cloud_doc(&self, collection: &str, doc_id: &str) -> Option<Value> {
        self.fetch_cloud_doc_meta(collection, doc_id)
            .await
            .map(|(value, _)| value)
    }

    /// Run a single-equality structured query LIVE against Firestore.
    /// Returns converted documents (may be empty).
    pub async fn query_where_eq(
        &self,
        collection: &str,
        field: &str,
        value: &Value,
    ) -> Result<Vec<Value>, String> {
        let url = format!("{}:runQuery{}", self.base_url(), self.cred_qs(true));
        let body = json!({
            "structuredQuery": {
                "from": [{ "collectionId": collection, "allDescendants": false }],
                "where": {
                    "fieldFilter": {
                        "field": { "fieldPath": field },
                        "op": "EQUAL",
                        "value": Self::json_val_to_firestore(value)
                    }
                },
                "limit": 500
            }
        });
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .post(&url)
            .headers(headers)
            .json(&body)
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !res.status().is_success() {
            return Err(format!("runQuery failed: {}", res.status()));
        }
        let arr: Value = res.json().await.map_err(|e| e.to_string())?;
        let docs = arr
            .as_array()
            .map(|a| {
                a.iter()
                    .filter_map(|d| {
                        let parsed = Self::firestore_doc_to_json(d);
                        if parsed.get("id").is_some() {
                            Some(parsed)
                        } else {
                            None
                        }
                    })
                    .collect()
            })
            .unwrap_or_default();
        Ok(docs)
    }

    /// Execute an atomic Firestore commit (writes + transforms together).
    /// Every write in the array is applied atomically or none are.
    /// Write shapes (Firestore REST):
    ///   update: { "update": { "name": <doc path>, "fields": {...} }, "updateMask": { "fieldPaths": [...] } }
    ///   increment transform: { "transform": { "document": <doc path>, "fieldTransforms": [{ "fieldPath": "x", "increment": { "doubleValue": 1.0 } }] } }
    ///   append transform:    { "fieldPath": "arr", "appendMissingElements": { "values": [...] } }
    pub async fn commit_writes(&self, writes: &[Value]) -> Result<Value, String> {
        let url = format!("{}:commit{}", self.base_url(), self.cred_qs(true));
        let mut headers = reqwest::header::HeaderMap::new();
        self.auth_headers(&mut headers).await;
        let res = self
            .http
            .post(&url)
            .headers(headers)
            .json(&json!({ "writes": writes }))
            .send()
            .await
            .map_err(|e| e.to_string())?;
        if !res.status().is_success() {
            let status = res.status();
            let body = res.text().await.unwrap_or_default();
            return Err(format!("commit failed ({status}): {body}"));
        }
        res.json().await.map_err(|e| e.to_string())
    }

    /// Write an audit_logs entry for a sensitive admin action.
    pub async fn audit_log(&self, action: &str, target: &str, details: Value) {
        let id = format!("audit_{}_{}_{:04x}",
            chrono::Utc::now().timestamp_millis(),
            target.replace('/', "_"),
            chrono::Utc::now().timestamp_subsec_micros() & 0xFFFF);
        let doc = json!({
            "id": id,
            "action": action,
            "adminUid": "admin-panel",
            "targetId": target,
            "details": details,
            "timestamp": chrono::Utc::now().timestamp_millis()
        });
        if let Err(e) = self.write_document("audit_logs", &id, &doc).await {
            eprintln!("⚠️ [Audit] failed to write {}: {}", action, e);
        }
    }

    /// Update local cache after a successful server-authoritative mutation.
    pub fn cache_patch(&self, collection: &str, doc_id: &str, fields: &Map<String, Value>) {
        let mut cache = self.cache.write();
        let col = cache.entry(collection.to_string()).or_default();
        let doc = col.entry(doc_id.to_string()).or_insert_with(|| json!({ "id": doc_id }));
        if let Some(obj) = doc.as_object_mut() {
            for (k, v) in fields {
                obj.insert(k.clone(), v.clone());
            }
        }
        self.save_cache_to_disk_locked(&cache);
    }

    pub fn cache_put(&self, collection: &str, doc_id: &str, doc: &Value) {
        let mut cache = self.cache.write();
        cache
            .entry(collection.to_string())
            .or_default()
            .insert(doc_id.to_string(), doc.clone());
        self.save_cache_to_disk_locked(&cache);
    }

    // Background Cloud Synchronization

    pub async fn sync_collections_from_cloud(&self) {
        const PAGE_SIZE: usize = 300;
        const SAFETY_CAP: usize = 5000;

        let collections = ["tournaments", "users", "registrations", "deposits", "withdrawals", "system_config", "banners", "promos"];
        for col_name in collections {
            let mut page_token: Option<String> = None;
            let mut fetched = 0usize;
            let mut collected: Vec<Value> = Vec::new();

            loop {
                let query = match &page_token {
                    Some(token) => format!(
                        "pageSize={}&pageToken={}",
                        PAGE_SIZE,
                        Self::encode_query_component(token)
                    ),
                    None => format!("pageSize={}", PAGE_SIZE),
                };
                let url = format!(
                    "{}/{}{}",
                    self.base_url(),
                    col_name,
                    self.join_qs(true, &query)
                );
                let mut headers = reqwest::header::HeaderMap::new();
                self.auth_headers(&mut headers).await;
                match self.http.get(&url).headers(headers).send().await {
                    Ok(res) => {
                        if !res.status().is_success() {
                            eprintln!("⚠️ [Cloud Sync] Failed for '{}': Status {}", col_name, res.status());
                            break;
                        }
                        let body = match res.json::<Value>().await {
                            Ok(body) => body,
                            Err(e) => {
                                eprintln!("⚠️ [Cloud Sync] Invalid response for '{}': {}", col_name, e);
                                break;
                            }
                        };
                        let docs = match body.get("documents").and_then(|v| v.as_array()) {
                            Some(docs) => docs,
                            None => break,
                        };

                        for d in docs {
                            if fetched >= SAFETY_CAP {
                                break;
                            }
                            let parsed = Self::firestore_doc_to_json(d);
                            if parsed.get("id").and_then(|v| v.as_str()).is_some() {
                                collected.push(parsed);
                                fetched += 1;
                            }
                        }

                        if fetched >= SAFETY_CAP {
                            eprintln!(
                                "⚠️ [Cloud Sync] Safety cap of {} docs reached for '{}' — stopping pagination.",
                                SAFETY_CAP, col_name
                            );
                            break;
                        }

                        match body.get("nextPageToken").and_then(|v| v.as_str()).filter(|t| !t.is_empty()) {
                            Some(token) => page_token = Some(token.to_string()),
                            None => break,
                        }
                    }
                    Err(e) => {
                        eprintln!("⚠️ [Cloud Sync Error] for '{}': {}", col_name, e);
                        break;
                    }
                }
            }

            if !collected.is_empty() {
                let mut cache = self.cache.write();
                let col = cache.entry(col_name.to_string()).or_default();
                for parsed in collected {
                    if let Some(id) = parsed.get("id").and_then(|v| v.as_str()) {
                        col.insert(id.to_string(), parsed);
                    }
                }
                self.save_cache_to_disk_locked(&cache);
                println!("☁️ [Cloud Sync] Synced {} docs for '{}'", fetched, col_name);
            }
        }
    }

    fn encode_query_component(value: &str) -> String {
        let mut out = String::with_capacity(value.len());
        for byte in value.bytes() {
            match byte {
                b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => out.push(byte as char),
                _ => out.push_str(&format!("%{:02X}", byte)),
            }
        }
        out
    }

    // Conversion Helpers: Firestore Typed Representation <-> Standard JSON

    pub fn firestore_doc_to_json(doc: &Value) -> Value {
        let mut map = Map::new();
        if let Some(name) = doc.get("name").and_then(|v| v.as_str()) {
            if let Some(id) = name.split('/').next_back() {
                map.insert("id".to_string(), json!(id));
            }
        }

        if let Some(fields) = doc.get("fields").and_then(|v| v.as_object()) {
            for (k, v) in fields {
                map.insert(k.clone(), Self::firestore_val_to_json(v));
            }
        }
        Value::Object(map)
    }

    pub fn firestore_val_to_json(val: &Value) -> Value {
        if let Some(s) = val.get("stringValue").and_then(|v| v.as_str()) {
            return json!(s);
        }
        if let Some(i) = val.get("integerValue").and_then(|v| v.as_str()) {
            if let Ok(num) = i.parse::<i64>() {
                return json!(num);
            }
            return json!(i);
        }
        if let Some(d) = val.get("doubleValue").and_then(|v| v.as_f64()) {
            return json!(d);
        }
        if let Some(b) = val.get("booleanValue").and_then(|v| v.as_bool()) {
            return json!(b);
        }
        if let Some(arr) = val.get("arrayValue").and_then(|v| v.get("values")).and_then(|v| v.as_array()) {
            let converted: Vec<Value> = arr.iter().map(Self::firestore_val_to_json).collect();
            return json!(converted);
        }
        if let Some(m) = val.get("mapValue").and_then(|v| v.get("fields")).and_then(|v| v.as_object()) {
            let mut out = Map::new();
            for (k, v) in m {
                out.insert(k.clone(), Self::firestore_val_to_json(v));
            }
            return Value::Object(out);
        }
        if val.get("nullValue").is_some() {
            return Value::Null;
        }
        val.clone()
    }

    pub fn json_to_firestore_fields(obj: &Map<String, Value>) -> Value {
        let mut fields = Map::new();
        for (k, v) in obj {
            fields.insert(k.clone(), Self::json_val_to_firestore(v));
        }
        json!({ "fields": fields })
    }

    pub fn json_val_to_firestore(val: &Value) -> Value {
        match val {
            Value::Null => json!({ "nullValue": null }),
            Value::Bool(b) => json!({ "booleanValue": b }),
            Value::Number(n) => {
                if let Some(i) = n.as_i64() {
                    json!({ "integerValue": i.to_string() })
                } else if let Some(f) = n.as_f64() {
                    json!({ "doubleValue": f })
                } else {
                    json!({ "doubleValue": 0.0 })
                }
            }
            Value::String(s) => json!({ "stringValue": s }),
            Value::Array(arr) => {
                let converted: Vec<Value> = arr.iter().map(Self::json_val_to_firestore).collect();
                json!({ "arrayValue": { "values": converted } })
            }
            Value::Object(m) => {
                let mut fields = Map::new();
                for (k, v) in m {
                    fields.insert(k.clone(), Self::json_val_to_firestore(v));
                }
                json!({ "mapValue": { "fields": fields } })
            }
        }
    }

    // Local Persistence (Zero Deadlock)

    fn save_cache_to_disk_locked(&self, cache: &HashMap<String, HashMap<String, Value>>) {
        let dir = std::path::Path::new(".admin_state");
        let _ = std::fs::create_dir_all(dir);
        let path = dir.join("cache.json");
        let redacted = Self::redact_cache_credentials(cache);
        if let Ok(bytes) = serde_json::to_vec_pretty(&redacted) {
            let _ = std::fs::write(path, bytes);
        }
    }

    fn redact_cache_credentials(
        cache: &HashMap<String, HashMap<String, Value>>,
    ) -> HashMap<String, HashMap<String, Value>> {
        cache
            .iter()
            .map(|(collection, docs)| {
                let docs = docs
                    .iter()
                    .map(|(id, doc)| (id.clone(), Self::redact_value_credentials(doc)))
                    .collect();
                (collection.clone(), docs)
            })
            .collect()
    }

    fn redact_value_credentials(value: &Value) -> Value {
        match value {
            Value::Object(map) => {
                let mut out = Map::with_capacity(map.len());
                for (k, v) in map {
                    if k == "roomId" || k == "roomPassword" {
                        out.insert(k.clone(), Value::String("***REDACTED***".to_string()));
                    } else {
                        out.insert(k.clone(), Self::redact_value_credentials(v));
                    }
                }
                Value::Object(out)
            }
            Value::Array(arr) => {
                Value::Array(arr.iter().map(Self::redact_value_credentials).collect())
            }
            other => other.clone(),
        }
    }

    fn strip_redacted_credentials(value: &mut Value) {
        match value {
            Value::Object(map) => {
                map.retain(|_, v| v.as_str() != Some("***REDACTED***"));
                for v in map.values_mut() {
                    Self::strip_redacted_credentials(v);
                }
            }
            Value::Array(arr) => {
                for v in arr {
                    Self::strip_redacted_credentials(v);
                }
            }
            _ => {}
        }
    }

    fn load_cache_from_disk(&self) {
        let path = std::path::Path::new(".admin_state").join("cache.json");
        if let Ok(bytes) = std::fs::read(path) {
            if let Ok(mut loaded) = serde_json::from_slice::<HashMap<String, HashMap<String, Value>>>(&bytes) {
                for docs in loaded.values_mut() {
                    for doc in docs.values_mut() {
                        Self::strip_redacted_credentials(doc);
                    }
                }
                *self.cache.write() = loaded;
            }
        }
    }
}
