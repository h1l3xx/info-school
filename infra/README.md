# Учебный кластер Info School

Существующий сайт `https://egepolis.ru` работает в Docker Compose. Этот каталог
описывает **отдельный стенд** на том же физическом сервере, с новой БД и новыми
файлами. Production-тома и `.env.production` стенду не нужны.

Стенд уже развёрнут: оба узла `Ready`, приложение и мониторинг работают,
runner `infoschool-k8s-control` находится online. GitHub Actions успешно
развернул 1.1.0 и затем 1.2.0 после изменения кода. Текущая версия — `1.2.0`,
ревизия `42ee848e97b241725061241c4c87dddda75cc7f1`. Ссылки на оба запуска,
точные digests и скриншоты находятся в [отчёте](../docs/cluster-report.md).

Две настоящие KVM-машины создаёт Terraform/libvirt:

| VM | Роль K3s | Адрес | CPU / RAM | Диск |
|---|---|---|---|---|
| school-control | server, control plane | 10.77.0.10 | 2 vCPU / 4 GiB | 20 GiB |
| school-worker | agent, worker | 10.77.0.11 | 4 vCPU / 8 GiB | 50 GiB |

Сеть `10.77.0.0/24` — NAT через отдельный мост `virbr-school`. Физический
интерфейс сервера не подключается к этому мосту. Публичные 80/443 остаются у
production Caddy. Учебный NodePort 30080 и API 6443 слушают адреса гостевых VM.
Внешний доступ к стенду — через SSH-туннель. Не открывайте Flannel UDP 8472
в интернет ([требования K3s](https://docs.k3s.io/installation/requirements)).

Один физический сервер остаётся общей точкой отказа. PostgreSQL, Redis и Garage
имеют по одной реплике; `local-path` хранит данные на дисках VM. Это учебная
конфигурация, без отказоустойчивости БД и без автоматического восстановления
данных при потере Worker. Две VM выполняют требование Control + Worker,
но не обеспечивают доступность при отказе физического сервера.

## Создание окружения

Команды выполняются на гипервизоре из отдельного каталога
`/root/info-school-cluster`, **не** из `/root/info-school`.

1. Проверить `/dev/kvm`, свободную память и диск, доступность `/health` и `/ready`
   production. Для заданных размеров нужен запас минимум 14 GiB RAM и 80 GiB диска.
2. `bash infra/scripts/prepare-host.sh` устанавливает libvirt/KVM и скачивает
   Ubuntu 24.04 cloud image с проверкой SHA256. Это изменение хоста, его выполняют
   один раз. Скрипт не содержит перезагрузки сервера и не управляет Compose.
   На уже подготовленном хосте повторная установка не требуется.
3. Установить Terraform 1.10.5, проверив архив по официальному SHA256SUMS.
4. Скопировать публичный SSH-ключ в `infra/local/admin.pub` и создать переменные:

   ```bash
   umask 077
   python3 infra/scripts/init-terraform-vars.py --public-key infra/local/admin.pub
   terraform -chdir=infra/terraform init -lockfile=readonly
   terraform -chdir=infra/terraform plan -out=lab.tfplan
   terraform -chdir=infra/terraform apply lab.tfplan
   ```

   В plan должны быть только ресурсы `school-*`/`info-school`, без существующих
   production-ресурсов. SSH приватный ключ не передаётся в Terraform. Join token
   находится в state и cloud-init ISO; их нельзя публиковать. State, tfvars,
   kubeconfig и локальные секреты исключены из Git и Docker build context.
5. Дождаться `cloud-init status --wait` на обеих VM. Через SSH с Mac:

   ```bash
   ssh -J root@5.182.4.120 ubuntu@10.77.0.10 'sudo k3s kubectl get nodes -o wide'
   ssh -J root@5.182.4.120 ubuntu@10.77.0.11 'sudo cloud-init status --long'
   ```

   Должны появиться два разных узла `Ready`. У Worker роль в стандартном выводе
   может быть `<none>`: он присоединён как K3s agent и помечен
   `infoschool/role=worker`. Если Docker firewall хоста мешает выходу VM в сеть,
   сначала диагностировать счётчики FORWARD/DOCKER-USER. Не сбрасывать firewall,
   не отключать Docker iptables и не перезапускать Docker ради стенда.

Провайдер 0.8.3 читает attachment `file` обратно как `volume_id` того же
managed volume. Для этих двух полей задан `ignore_changes`; реальные пути
и QCOW2-драйвер проверяются через `virsh dumpxml`. Смена диска требует отдельной
миграции данных, а не обычного обновления приложения.

Если registry.terraform.io недоступен с гипервизора, на машине с доступом выполнить
`terraform providers mirror -platform=linux_amd64 /tmp/info-school-provider-mirror`
и передать зеркало на сервер. Terraform CLI config должен использовать
`filesystem_mirror` с путём к зеркалу — см. `terraform/terraform.rc.example`;
lock-файл проверяет checksums.
На текущем сервере config уже создан в `tools/terraform.rc`; перед командами
Terraform задать `TF_CLI_CONFIG_FILE=/root/info-school-cluster/tools/terraform.rc`.

## Первое развёртывание приложения

На административной машине нужны kubectl, Python 3 и доступ к API. Для Mac:

```bash
mkdir -p infra/local
ssh -J root@5.182.4.120 ubuntu@10.77.0.10 \
  'sudo cat /etc/rancher/k3s/k3s.yaml' > infra/local/admin-kubeconfig
chmod 600 infra/local/admin-kubeconfig
# Терминал 1: не закрывать во время администрирования.
ssh -N -L 16443:10.77.0.10:6443 -L 18080:10.77.0.10:30080 root@5.182.4.120
```

В сохранённой копии kubeconfig заменить только `server: https://127.0.0.1:6443`
на `server: https://127.0.0.1:16443`. В другом терминале:

```bash
export KUBECONFIG="$PWD/infra/local/admin-kubeconfig"
python3 infra/scripts/init-secrets.py --site-url http://localhost:18080
export BACKEND_IMAGE=ghcr.io/h1l3xx/info-school/backend:FULL_COMMIT_SHA
export FRONTEND_IMAGE=ghcr.io/h1l3xx/info-school/frontend:FULL_COMMIT_SHA
export EXPECTED_REVISION=FULL_COMMIT_SHA
bash infra/scripts/bootstrap-app.sh
```

Вместо `FULL_COMMIT_SHA` указать существующие теги первого успешного build.
`bootstrap` в Kustomization — заполнитель, готовых образов с этим тегом нет.
Оба контейнерных пакета GHCR открыты для скачивания и связаны с репозиторием,
который имеет к ним Actions Admin access. Pull secret и постоянный PAT
в Kubernetes не нужны. Если позже packages станут приватными, потребуется
отдельный imagePullSecret с read-only токеном и ссылка в обоих Deployment.

Скрипт создаёт секреты из **новых локальных файлов**, StatefulSets с PVC,
инициализирует Garage и три бакета, применяет Deployment и проверяет rollout.
В учебном стенде один S3-ключ используется для записи и подписания ссылок.
Production сохраняет свою существующую схему с отдельным read-only ключом.
Повторная генерация секретов поверх существующих запрещена скриптом, чтобы
случайно не рассинхронизировать пароль PostgreSQL и ключи Garage.

Админка стенда: `http://localhost:18080`; созданные учётные данные записаны в
`infra/local/app.env`. Backend `/version` и frontend `/version.json` должны
возвращать одну и ту же ревизию. Тестовые данные вводятся через приложение;
production-базу для демонстрации копировать не требуется.

## Мониторинг и алерты

```bash
bash infra/scripts/install-monitoring.sh
```

Закреплён Helm chart `kube-prometheus-stack` 96.11.1. Он устанавливает
Prometheus Operator, Prometheus, Grafana, Alertmanager, kube-state-metrics и
node-exporter DaemonSet на **обоих** узлах. ServiceMonitor собирает Ktor `/metrics`.
Стандартные дашборды показывают состояние Kubernetes; собственный
`Info School / Cluster and machines` показывает CPU, RAM, корневой диск по
`instance`, Ready-узлы, pod'ы и память контейнеров.

Grafana: `http://localhost:18080/grafana/d/info-school-cluster/`, логин/пароль в
`infra/local/grafana.env`. Prometheus и Alertmanager доступны через port-forward,
без публикации в интернет:

```bash
kubectl -n monitoring port-forward service/monitor-kube-prometheus-st-prometheus 19090:9090
kubectl -n monitoring port-forward service/monitor-kube-prometheus-st-alertmanager 19093:9093
```

Правила: CPU >85% 10 минут, RAM >85% 10 минут, свободный диск <15% 10 минут,
узел NotReady 2 минуты, нет доступной реплики backend 2 минуты. События видны
в Prometheus/Alertmanager. Внешняя доставка уведомлений не включена: для неё
нужно добавить реальный receiver и его секреты. Недоступные извне loopback
эндпоинты K3s scheduler/controller/etcd исключены из scrape.
Scrape Grafana использует `/grafana/metrics`, чтобы не уходить на redirect
публичного `root_url`. Внешних получателей уведомлений нет.

## GitHub Actions: обновление после push

Основная конфигурация: [cluster.yml](../.github/workflows/cluster.yml).
Существующий `.gitlab-ci.yml` оставлен для прежних лабораторных.

```text
push в main → backend tests + frontend tests/build + infra validation
            → сборка backend и frontend → GHCR (тег = полный SHA)
            → deploy в K3s по digest → rollout status → /ready + обе /version
```

Сборки проходят на GitHub-hosted runners. Job `deploy` запускается только для
основной ветки на отдельном self-hosted runner **внутри учебной VM**, с меткой
`infoschool-k8s`. Чужие PR не выполняются на этом runner. Он не должен иметь
доступа к production Docker socket, `/root/info-school` или ключу root хоста.

Перед первым запуском нужны:

- runner Linux x64 с Git, Python 3, curl, kubectl совместимой версии; зарегистрировать
  как repository runner в Settings → Actions → Runners. Служба работает отдельным
  пользователем `runner`, без sudo;
- kubeconfig для `github-deployer` в `~runner/.kube/config`, адрес API
  `https://10.77.0.10:6443`. RBAC из `k8s/deployer.yaml` ограничен namespace
  `info-school`; кластерные ресурсы, мониторинг и app-secrets job не меняет;
- namespace, секреты, PVC, Garage и мониторинг, созданные при bootstrap;
- право workflow `packages: write` (уже задано в YAML) и открытые packages GHCR;
- environment `cluster-lab` без обязательного ручного подтверждения, если нужна
  полностью автоматическая выкладка после push.

Runner настраивается один раз. Для service account можно создать отдельный Secret
типа `kubernetes.io/service-account-token` с аннотацией
`kubernetes.io/service-account.name: github-deployer`, получить CA/token под
админской учётной записью и записать kubeconfig с правами 600 только у runner.
Токен не включать в исходники и отчёт. Для kubectl из K3s явно задать
`KUBECONFIG=/home/runner/.kube/config`: это уже сделано в workflow и
systemd drop-in из `setup-runner.sh`. Права системного kubeconfig не менять.

Для подготовки kubeconfig есть `scripts/make-runner-kubeconfig.py`, для установки
проверенного официального runner-архива — `scripts/setup-runner.sh`. Второй скрипт
выполняется только внутри Control VM и принимает пути к архиву, временному
registration token и kubeconfig. Регистрация текущего runner уже выполнена.

Для демонстрации двух версий сначала отправить версию 1.1.0, сохранить SHA,
ссылку на pipeline и `/version`. Затем добавить небольшую фичу, изменить `VERSION`
на 1.2.0 и сделать следующий push. Pipeline сам соберёт **оба** образа и применит
новые digests. Проверить новую ревизию обоих компонентов, статус rollout и
сохранность созданной на первой версии учебной записи в БД.

Backend — одна реплика с `maxSurge: 1`, frontend — две. Readiness не допускает
трафик к неготовой новой реплике. Два Deployment обновляются последовательно,
поэтому при изменении API нужен обратно совместимый переход. Автоматический
rollback схемы БД и атомарное обновление двух компонентов не реализованы.
При ошибке job становится красным, диагностика сохраняется в Actions.
Откат кода выполняется через `git revert` в `main` и следующий push. Pipeline
соберёт новую ревизию с восстановленным кодом. Запуск на произвольном теге
не выполняет deploy: выкладка разрешена только из основной ветки.

## Доказательства для сдачи

Использовать [отчёт](../docs/cluster-report.md) и
[список необходимых скриншотов](../docs/cluster-evidence/README.md).
Не публиковать содержимое Secrets, kubeconfig, tfvars/state, пароли и токены.
Данные о фактически выполненных шагах заполняются после проверки, а не по
наличию конфигурационных файлов.
