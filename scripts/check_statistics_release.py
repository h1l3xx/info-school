"""Read-only release reconciliation. Run on the production host from the repo root.

Uses runtime configuration privately, never prints credentials, tokens or user payloads.
Short-lived diagnostic JWTs are held in memory; no users, sessions or answers are changed.
"""
import base64
import collections
import datetime
import hashlib
import hmac
import json
import math
import statistics
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request


COMPOSE = ["docker", "compose", "-f", "docker-compose.prod.yml", "--env-file", ".env.production"]


def command(*args):
    return subprocess.check_output(args, text=True).strip()


def sql(query):
    return json.loads(command(*COMPOSE, "exec", "-T", "postgres", "psql", "-U", "infoschool",
                              "-d", "infoschool", "-At", "-v", "ON_ERROR_STOP=1", "-c", query))


def request(url, token=None, expected_status=200, basic=None):
    headers = {}
    if token:
        headers["Authorization"] = "Bearer " + token
    if basic:
        headers["Authorization"] = "Basic " + base64.b64encode(basic.encode()).decode()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=15) as response:
            status, body = response.status, response.read()
    except urllib.error.HTTPError as error:
        status, body = error.code, error.read()
    assert status == expected_status, f"HTTP {status}, expected {expected_status}: {urllib.parse.urlparse(url).path}"
    return json.loads(body, parse_constant=lambda value: (_ for _ in ()).throw(ValueError("nonfinite JSON")))


def equal(actual, expected, label):
    if expected is None:
        assert actual is None, label + ": expected no evidence"
    else:
        assert actual is not None and math.isfinite(actual) and math.isclose(actual, expected, rel_tol=1e-9, abs_tol=1e-6), label


def main():
    config = json.loads(command(*COMPOSE, "config", "--format", "json"))
    secret = config["services"]["backend"]["environment"]["JWT_SECRET"]
    base_url = "https://" + config["services"]["caddy"]["environment"]["DOMAIN"]

    def token(user_id, role):
        def encode(value):
            return base64.urlsafe_b64encode(json.dumps(value, separators=(",", ":")).encode()).decode().rstrip("=")
        payload = encode({"alg": "HS256", "typ": "JWT"}) + "." + encode({
            "iss": "info-school", "aud": "info-school-users", "sub": str(user_id),
            "role": role, "exp": int(time.time()) + 300,
        })
        signature = base64.urlsafe_b64encode(hmac.new(secret.encode(), payload.encode(), hashlib.sha256).digest()).decode().rstrip("=")
        return payload + "." + signature

    admin_id = sql("SELECT to_json(id) FROM users WHERE role='ADMIN' AND active ORDER BY id LIMIT 1")
    admin_token = token(admin_id, "ADMIN")
    students = sql("SELECT coalesce(json_agg(id ORDER BY id), '[]') FROM users WHERE role='STUDENT'")
    rows = sql("""
        WITH first AS (SELECT DISTINCT ON (assignment_id) * FROM submissions ORDER BY assignment_id,id),
        latest AS (SELECT DISTINCT ON (assignment_id) * FROM submissions ORDER BY assignment_id,id DESC),
        answers AS (
            SELECT a.submission_id, count(*) AS answers, min(q.revision) AS revision,
                count(DISTINCT q.revision) AS revisions, sum(q.points) AS maximum,
                count(*) FILTER (WHERE q.points>0 AND CASE WHEN q.type='TEXT_OPEN'
                    THEN a.curator_score IS NOT NULL AND a.curator_score BETWEEN 0 AND q.points
                    ELSE a.is_correct IS NOT NULL AND a.score BETWEEN 0 AND q.points END) AS evaluated,
                sum(CASE WHEN q.points>0 AND CASE WHEN q.type='TEXT_OPEN'
                    THEN a.curator_score IS NOT NULL AND a.curator_score BETWEEN 0 AND q.points
                    ELSE a.is_correct IS NOT NULL AND a.score BETWEEN 0 AND q.points END
                    THEN CASE WHEN q.type='TEXT_OPEN' THEN a.curator_score ELSE a.score END ELSE 0 END) AS earned,
                sum(CASE WHEN q.points>0 AND CASE WHEN q.type='TEXT_OPEN'
                    THEN a.curator_score IS NOT NULL AND a.curator_score BETWEEN 0 AND q.points
                    ELSE a.is_correct IS NOT NULL AND a.score BETWEEN 0 AND q.points END THEN q.points ELSE 0 END) AS evaluated_max
            FROM submission_answers a JOIN homework_questions q ON q.id=a.question_id GROUP BY a.submission_id
        ) SELECT coalesce(json_agg(json_build_object(
            'sid',ha.student_id,'hw',ha.homework_id,'topic',h.topic_id,
            'submitted',f.id IS NOT NULL,'submitted_at',f.submitted_at,'deadline',coalesce(ha.due_date_override,h.due_date),
            'status',l.status,'evaluated',coalesce(a.evaluated,0),'earned',coalesce(a.earned,0),'evaluated_max',coalesce(a.evaluated_max,0),
            'percent',CASE WHEN f.status IN ('GRADED','RETURNED') AND a.maximum>0 AND a.evaluated=a.answers
                AND a.revisions=1 AND a.answers=(SELECT count(*) FROM homework_questions q WHERE q.homework_id=ha.homework_id AND q.revision=a.revision)
                THEN 100.0*a.earned/a.maximum END
        )), '[]') FROM homework_assignments ha JOIN homeworks h ON h.id=ha.homework_id
        JOIN users u ON u.id=ha.student_id AND u.role='STUDENT'
        LEFT JOIN first f ON f.assignment_id=ha.id LEFT JOIN latest l ON l.assignment_id=ha.id
        LEFT JOIN answers a ON a.submission_id=f.id
    """)

    def verify(payload, selected):
        percentages = [r["percent"] for r in selected if r["percent"] is not None]
        mean = statistics.mean(percentages) if percentages else None
        equal(payload["averageTrialScore"], mean, "initial result")
        equal(payload["completionRate"], 100 * sum(r["submitted"] for r in selected) / len(selected) if selected else 0, "submission rate")
        maximum = sum(r["evaluated_max"] for r in selected)
        equal(payload["correctAnswersRate"], 100 * sum(r["earned"] for r in selected) / maximum if maximum else None, "checked-answer points")
        for key, value in {
            "totalAssignments": len(selected), "submittedAssignments": sum(r["submitted"] for r in selected),
            "gradedAssignments": sum(r["status"] == "GRADED" for r in selected),
            "pendingAssignments": sum(r["status"] in ("SUBMITTED", "IN_REVIEW") for r in selected),
            "returnedAssignments": sum(r["status"] == "RETURNED" for r in selected),
            "assessedAssignments": len(percentages), "evaluatedAnswers": sum(r["evaluated"] for r in selected),
            "unthemedAssignments": sum(r["topic"] is None for r in selected),
        }.items():
            assert payload[key] == value, key
        now = datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None)
        due = [r for r in selected if r["deadline"] and datetime.datetime.fromisoformat(r["deadline"]) <= now]
        assert payload["dueAssignments"] == len(due), "due denominator"
        assert payload["overdueAssignments"] == sum(not r["submitted"] for r in due), "overdue count"
        equal(payload["dueCompletionRate"], 100 * sum(r["submitted"] for r in due) / len(due) if due else None, "due completion")
        equal(payload["onTimeRate"], 100 * sum(r["submitted"] and datetime.datetime.fromisoformat(r["submitted_at"]) <= datetime.datetime.fromisoformat(r["deadline"]) for r in due) / len(due) if due else None, "on-time rate")
        grouped = collections.defaultdict(list)
        for row in selected:
            if row["percent"] is not None:
                grouped[row["hw"]].append(row["percent"])
        assert len(payload["trialHistory"]) == len(grouped), "history coverage"
        for item in payload["trialHistory"]:
            equal(item["score"], statistics.mean(grouped[item["id"]]), "history result")
            assert item["assessedAssignments"] == len(grouped[item["id"]]), "history samples"
        for topic in payload["topicStats"]:
            topic_rows = [r for r in selected if r["topic"] == topic["topic"]["id"]]
            scores = [r["percent"] for r in topic_rows if r["percent"] is not None]
            equal(topic["averageScore"], statistics.mean(scores) if scores else None, "topic mean")
            maximum = sum(r["evaluated_max"] for r in topic_rows)
            equal(topic["correctRate"], 100 * sum(r["earned"] for r in topic_rows) / maximum if maximum else None, "topic points")
        return mean

    aggregate = request(base_url + "/api/statistics/aggregated", admin_token)
    mean = verify(aggregate, rows)
    system = request(base_url + "/api/admin/stats", admin_token)
    equal(system["averageGrade"], mean, "system mean")
    for sid in students:
        selected = [r for r in rows if r["sid"] == sid]
        personal = request(base_url + "/api/statistics/student/" + str(sid), admin_token)
        individual_mean = verify(personal, selected)
        summary = request(base_url + "/api/admin/students/" + str(sid) + "/detail", admin_token)["stats"]
        equal(summary["averageGrade"], individual_mean, "student summary mean")
        assert summary["gradedHomeworks"] == personal["gradedAssignments"], "student summary current status"
    for topic_id in sorted({r["topic"] for r in rows if r["topic"] is not None}):
        verify(request(base_url + "/api/statistics/aggregated?topicId=" + str(topic_id), admin_token),
               [r for r in rows if r["topic"] == topic_id])
    if len(students) >= 2:
        student_token = token(students[0], "STUDENT")
        request(base_url + "/api/statistics/my", student_token)
        request(base_url + "/api/statistics/student/" + str(students[1]), student_token, 403)
        request(base_url + "/api/statistics/aggregated", student_token, 403)
    request(base_url + "/api/statistics/aggregated", expected_status=401)
    request(base_url + "/health")
    request(base_url + "/ready")
    print(json.dumps({"statistics_reconciliation": "PASS", "students_verified": len(students),
                      "initial_works": aggregate["assessedAssignments"], "mean_percent": round(mean, 2) if mean is not None else None,
                      "currently_graded": aggregate["gradedAssignments"], "overdue": aggregate["overdueAssignments"]}))

    def internal(service, port):
        container = command(*COMPOSE, "ps", "-q", service)
        address = command("docker", "inspect", "-f", "{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}", container)
        return "http://" + address + ":" + str(port)

    prometheus = internal("prometheus", 9090)
    grafana_env = config["services"]["grafana"]["environment"]
    dashboard = request(internal("grafana", 3000) + "/api/dashboards/uid/egepolis-infra",
                        basic=grafana_env["GF_SECURITY_ADMIN_USER"] + ":" + grafana_env["GF_SECURITY_ADMIN_PASSWORD"])["dashboard"]
    queries = [t["expr"] for p in dashboard["panels"] for t in p.get("targets", [])]
    for query in queries:
        result = request(prometheus + "/api/v1/query?" + urllib.parse.urlencode({"query": query}))
        assert result["status"] == "success", "PromQL execution"
        assert all(s["value"][1] not in ("NaN", "+Inf", "-Inf") for s in result["data"]["result"]), "nonfinite metric"
    for query in ('pg_up{job="postgres"}', 'redis_up{job="redis"}', 'probe_success{job="site",instance="https://egepolis.ru/ready"}'):
        result = request(prometheus + "/api/v1/query?" + urllib.parse.urlencode({"query": query}))["data"]["result"]
        assert result and all(s["value"][1] == "1" for s in result), "dependency readiness metric"
    print(json.dumps({"monitoring_reconciliation": "PASS", "queries_verified": len(queries),
                      "dependencies": "PostgreSQL / Redis / readiness probe OK"}))


if __name__ == "__main__":
    main()
