# consultantplus-spark-session-metrics

Spark/Scala решение тестового задания по обработке логов пользовательских сессий КонсультантПлюс.

## Задача

На вход подаётся набор логов пользовательских сессий. Необходимо:

1. Посчитать количество карточечных поисков, в выдаче которых присутствует документ `ACC_45616`.
2. Посчитать количество открытий каждого документа по дням, если документ был найден через быстрый поиск (`QS`).

Особенности входных данных:

- логи хранятся в каталоге `Сессии`;
- файлы имеют кодировку `cp1251`;
- формат событий меняется со временем;
- часть записей повреждена или неполна;
- события поиска и их результаты могут занимать несколько строк.

## Используемый стек

- Java 17
- Scala 2.12
- Apache Spark 3.5
- Maven

## Структура проекта

```text
.
├── pom.xml
├── task.md
├── Сессии/
├── output/
│   ├── card_search_acc_45616.txt
│   ├── quick_search_doc_opens_by_day.csv
│   ├── warnings.txt
│   └── warnings_summary.txt
└── src
    ├── main/scala/ru/mnntn/dehw
    │   ├── Main.scala
    │   ├── MetricsCalculator.scala
    │   ├── SessionParser.scala
    │   └── model.scala
    └── test/scala/ru/mnntn/dehw
        └── SessionParserTest.scala
```

## Как работает решение

### 1. Чтение данных

Spark читает файлы из каталога `Сессии` целиком через `binaryFiles`, после чего каждый файл декодируется из `windows-1251`.

Такой способ выбран намеренно:

- события в логах многострочные;
- для корректного разбора важно сохранять границы файла;
- обычное построчное чтение усложняет восстановление структуры события.

### 2. Парсинг

Парсер обрабатывает события:

- `SESSION_START`
- `SESSION_END`
- `QS`
- `CARD_SEARCH_START ... CARD_SEARCH_END`
- `DOC_OPEN`

Для `QS` и `CARD_SEARCH` блок результатов читается до следующего известного события.

Если строка повреждена или неполна, приложение:

- не падает;
- пропускает некорректную запись;
- сохраняет предупреждение в `warnings.txt`.

### 3. Расчёт метрик

#### Метрика 1

Считается количество событий `CARD_SEARCH`, в выдаче которых найден документ `ACC_45616`.

#### Метрика 2

Для каждого `DOC_OPEN` проверяется:

- существует ли поиск с тем же `searchId`;
- является ли этот поиск быстрым поиском (`QS`);
- был ли открытый документ в выдаче именно этого быстрого поиска.

После этого открытия агрегируются по ключу:

- дата открытия;
- идентификатор документа.

## Результаты запуска на предоставленных данных

Результаты текущего запуска:

- `ACC_45616 card search count = 479`
- `Quick search doc/day rows = 70807`
- `Warnings count = 6566`

Файлы с результатами:

- `output/card_search_acc_45616.txt`
- `output/quick_search_doc_opens_by_day.csv`
- `output/warnings.txt`
- `output/warnings_summary.txt`

Предупреждения относятся к повреждённым строкам во входных логах, в основном к неполным `DOC_OPEN` без timestamp. Такие записи не могут быть надёжно использованы в дневной агрегации, поэтому логируются и исключаются из расчётов.

## Сборка и запуск

### Сборка

```bash
mvn clean package
```

### Запуск из IntelliJ IDEA

Создайте `Application` configuration:

- `Main class`: `ru.mnntn.dehw.Main`
- `Program arguments`: `Сессии`
- `JRE`: `JDK 17`
- `VM options`:

```text
--add-exports=java.base/sun.nio.ch=ALL-UNNAMED --add-opens=java.base/java.nio=ALL-UNNAMED
```

### Запуск из командной строки

```bash
java \
  --add-exports=java.base/sun.nio.ch=ALL-UNNAMED \
  --add-opens=java.base/java.nio=ALL-UNNAMED \
  -cp target/classes:$(mvn -q -Dexec.classpathScope=runtime -DincludeScope=runtime -DskipTests exec:exec -Dexec.executable=echo -Dexec.args='%classpath') \
  ru.mnntn.dehw.Main Сессии
```

Если удобнее, можно запускать напрямую из IntelliJ IDEA, это основной сценарий для данного проекта.

## Тесты

Запуск тестов:

```bash
mvn test
```

Покрыты базовые сценарии:

- разбор `QS`;
- разбор `CARD_SEARCH`;
- связывание `DOC_OPEN` с поиском по `searchId`;
- поддержка альтернативного формата timestamp;
- игнорирование некорректных открытий, которые нельзя подтвердить через `QS`.
