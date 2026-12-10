package com.editorial.ai.service.export;

import com.editorial.ai.configuration.PipelineConfig;
import com.editorial.ai.model.entity.DatasetSample;
import com.editorial.ai.model.enums.DataSourceType;
import com.editorial.ai.model.enums.EngagementLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Service
@RequiredArgsConstructor
@Slf4j
public class SyntheticDemoGenerator {

    private static final List<String> GOOD_TOPICS = List.of(
            "Архитектура микросервисов на Spring Boot",
            "Оптимизация SQL-запросов в PostgreSQL",
            "Практика работы с нейросетями на Java и DJL",
            "Как построить надёжный CI/CD-пайплайн",
            "Кэширование в распределённых системах с Redis",
            "Асинхронная обработка событий через Kafka",
            "Паттерны отказоустойчивости: Circuit Breaker и Retry",
            "Проектирование REST API для высоконагруженных сервисов",
            "Мониторинг и трассировка микросервисов в продакшене",
            "Профилирование памяти и GC в JVM 21"
    );

    private static final List<String> GOOD_TITLE_PREFIXES = List.of(
            "Подробный разбор:",
            "Практический гайд:",
            "Опыт команды:",
            "Чек-лист по теме:",
            "Как мы решали задачу:",
            "Инженерные заметки:",
            "Разбор ошибок и лучшие практики:",
            "Пошаговое руководство:"
    );

    private static final List<String> GOOD_INTROS = List.of(
            "В современном бэкенде правильный выбор архитектуры напрямую влияет на стабильность и стоимость сопровождения системы.",
            "На практике разработчики часто сталкиваются с неочевидными узкими местами уже после выхода сервиса в продакшен.",
            "В этой статье мы разберём реальный сценарий проектирования и покажем, какие метрики важно контролировать с первого дня.",
            "При росте нагрузки стандартные подходы перестают работать, поэтому требуется системный пересмотр узких мест.",
            "За последние годы экосистема Java заметно изменилась, открыв новые возможности для компактных и быстрых сервисов.",
            "Перед началом реализации полезно зафиксировать ограничения предметной области и требования к задержкам.",
            "Многие проблемы производительности можно предотвратить ещё на этапе проектирования схемы данных и контрактов.",
            "Рассмотрим пошагово, как выстроить процесс так, чтобы избежать деградации под пиковой нагрузкой."
    );

    private static final List<String> GOOD_BODIES = List.of(
            "Ключевой шаг — разделить горячий путь обработки запросов и фоновую аналитику, чтобы тяжёлые операции не блокировали пользователей. Вместе с этим стоит добавить строгую валидацию входных данных и таймауты на сетевые вызовы.",
            "Измерения показали, что грамотное индексирование и отказ от лишних соединений таблиц сокращают время отклика в несколько раз. Дополнительно рекомендуется фиксировать план выполнения запросов и отслеживать регрессии.",
            "Для воспроизводимости результатов важно изолировать конфигурацию, фиксировать случайные зерна и отделять обучающие выборки от тестовых. Это исключает утечку данных и даёт честную оценку качества.",
            "При интеграции нескольких сервисов необходимо учитывать идемпотентность операций и корректную обработку повторных попыток. Чёткие контракты DTO и версионирование API сильно упрощают развитие проекта.",
            "Настройка пулов соединений и буферов позволяет сгладить всплески трафика без лишнего расхода памяти. Логирование структурированных событий помогает быстро находить корень инцидента.",
            "Автоматическое тестирование критических сценариев снижает риск поломок при рефакторинге. Особенно важно проверять граничные случаи, пустые значения и временные окна.",
            "Регулярный аудит зависимостей и профилирование горячих участков кода дают ощутимый прирост пропускной способности без усложнения инфраструктуры.",
            "Практика показывает, что простые и прозрачные решения почти всегда выигрывают у переусложнённых абстракций на длинной дистанции."
    );

    private static final List<String> GOOD_CONCLUSIONS = List.of(
            "В итоге команда получает предсказуемую систему, которую легко масштабировать и поддерживать в дальнейшем.",
            "Применение описанных принципов позволяет сократить количество инцидентов и ускорить выпуск новых функций.",
            "Собранные метрики подтверждают эффективность подхода как для небольших проектов, так и для крупных платформ.",
            "Если внедрять эти улучшения поэтапно, эффект заметен уже на первых итерациях без остановки разработки.",
            "Надеемся, этот разбор поможет вам избежать типичных ошибок и сэкономить время при разработке.",
            "Делитесь своим опытом и вопросами в комментариях — разберём альтернативные сценарии.",
            "Сохраняйте чек-лист в закладки и применяйте при следующем аудите вашего сервиса.",
            "Грамотная инженерная дисциплина остаётся главным фактором успеха любого цифрового продукта."
    );

    private static final List<String> REJECTED_TITLES = List.of(
            "Срочно посмотрите это!!!",
            "Шок! Простой способ заработать",
            "Тестовая статья 123",
            "Купите курс прямо сейчас",
            "Без названия",
            "Почему все ошибаются (нет)",
            "Черновик заметки про код",
            "Лучший лайфхак дня!!!"
    );

    private static final List<String> REJECTED_BODIES = List.of(
            "Короткий текст без деталей и структуры.",
            "Переходите по ссылке в профиле, там всё подробно рассказано, подробности внутри.",
            "Проверка публикации, позже допишу основной материал и добавлю примеры.",
            "Слишком мало полезной информации, сплошная реклама и общие слова без фактов.",
            "Просто набор мыслей без раскрытия темы, аргументов и практических выводов.",
            "Нажмите лайк и подпишитесь, остальное вы узнаете в следующем посте скоро.",
            "Текст скопирован частично, отсутствует контекст и пояснения к терминам.",
            "Повторяющийся шаблонный фрагмент текста для заполнения формы отправки."
    );

    private static final List<String> REJECTED_TAILS = List.of(
            "Подробности позже.",
            "Не пропустите акцию!",
            "Тест тест тест.",
            "Жми сюда скорее.",
            "Конец заметки.",
            "Комментируйте быстрее!",
            "Без комментариев.",
            "Обновление скоро."
    );

    @Value("${dataset.synthetic-count:400}")
    private int defaultCount;

    private final PipelineConfig pipelineConfig;

    public List<DatasetSample> generate(Instant snapshotTs) {
        return generate(snapshotTs, defaultCount);
    }

    public List<DatasetSample> generate(Instant snapshotTs, int count) {
        Random random = new Random(pipelineConfig.getSplit().getSeed());
        List<DatasetSample> samples = new ArrayList<>(count);

        for (int i = 1; i <= count; i++) {
            boolean approved = random.nextDouble() < 0.65;
            Instant createdAt = snapshotTs.minusSeconds(random.nextInt(86_400 * 30));

            if (approved) {
                samples.add(buildApprovedSample(i, snapshotTs, createdAt, random));
            } else {
                samples.add(buildRejectedSample(i, snapshotTs, createdAt, random));
            }
        }

        log.info("Generated {} synthetic demo samples (seed={})", samples.size(), pipelineConfig.getSplit().getSeed());
        return samples;
    }

    private DatasetSample buildApprovedSample(int index, Instant snapshotTs, Instant createdAt, Random random) {
        String topic = pick(GOOD_TOPICS, random);
        String title = pick(GOOD_TITLE_PREFIXES, random) + " " + topic + " (#" + (index % 17 + 1) + ")";

        double tier = random.nextDouble(); // 0..0.35 LOW, 0.35..0.75 MEDIUM, 0.75..1.0 HIGH
        StringBuilder contentBuilder = new StringBuilder();
        contentBuilder.append(pick(GOOD_INTROS, random)).append(" ")
                .append(pick(GOOD_BODIES, random)).append(" ");
        if (tier >= 0.35) {
            contentBuilder.append(pick(GOOD_BODIES, random)).append(" ");
        }
        contentBuilder.append(pick(GOOD_CONCLUSIONS, random));
        String content = contentBuilder.toString();

        boolean hasCover = random.nextDouble() < 0.80;
        int imagesCount = hasCover ? (1 + random.nextInt(4)) : random.nextInt(2);

        boolean newAuthor = random.nextDouble() < 0.30;
        double authorApprovalRate = newAuthor
                ? pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate()
                : 0.55 + random.nextDouble() * 0.43;

        long likes;
        long dislikes;
        long comments;
        if (tier < 0.35) {
            likes = random.nextInt(4);
            dislikes = random.nextInt(2);
            comments = random.nextInt(2);
        } else if (tier < 0.75) {
            likes = 5 + random.nextInt(12);
            dislikes = random.nextInt(3);
            comments = 1 + random.nextInt(5);
        } else {
            likes = 20 + random.nextInt(35);
            dislikes = random.nextInt(4);
            comments = 4 + random.nextInt(12);
        }

        PipelineConfig.Engagement.Weights weights = pipelineConfig.getEngagement().getWeights();
        double score = weights.getW1Positive() * likes
                - weights.getW2Dislike() * dislikes
                + weights.getW3Comments() * comments;

        return DatasetSample.builder()
                .id("syn_" + index)
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .textHash(null)
                .snapshotTs(snapshotTs)
                .createdAt(createdAt)
                .title(title)
                .content(content)
                .hasCover(hasCover)
                .imagesCount(imagesCount)
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(authorApprovalRate)
                .newAuthor(newAuthor)
                .approvalLabel(1)
                .hasApprovalTarget(true)
                .engagementScore(score)
                .engagementLevel(classifyEngagement(score))
                .hasEngagementTarget(true)
                .build();
    }

    private DatasetSample buildRejectedSample(int index, Instant snapshotTs, Instant createdAt, Random random) {
        String title = pick(REJECTED_TITLES, random) + " (" + index + ")";
        String content = pick(REJECTED_BODIES, random) + " " + pick(REJECTED_TAILS, random);

        boolean hasCover = random.nextDouble() < 0.20;
        int imagesCount = random.nextDouble() < 0.25 ? 1 : 0;

        boolean newAuthor = random.nextDouble() < 0.50;
        double authorApprovalRate = newAuthor
                ? pipelineConfig.getAuthorHistory().getDefaultNewAuthorApprovalRate()
                : 0.10 + random.nextDouble() * 0.45;

        return DatasetSample.builder()
                .id("syn_" + index)
                .dataSourceType(DataSourceType.SYNTHETIC_DEMO)
                .synthetic(true)
                .textHash(null)
                .snapshotTs(snapshotTs)
                .createdAt(createdAt)
                .title(title)
                .content(content)
                .hasCover(hasCover)
                .imagesCount(imagesCount)
                .titleLength(title.length())
                .contentLength(content.length())
                .authorApprovalRate(authorApprovalRate)
                .newAuthor(newAuthor)
                .approvalLabel(0)
                .hasApprovalTarget(true)
                .engagementScore(null)
                .engagementLevel(null)
                .hasEngagementTarget(false)
                .build();
    }

    private EngagementLevel classifyEngagement(double score) {
        PipelineConfig.Engagement.Thresholds thresholds = pipelineConfig.getEngagement().getThresholds();
        if (score < thresholds.getMediumMin()) {
            return EngagementLevel.LOW;
        }
        if (score < thresholds.getHighMin()) {
            return EngagementLevel.MEDIUM;
        }
        return EngagementLevel.HIGH;
    }

    private String pick(List<String> items, Random random) {
        return items.get(random.nextInt(items.size()));
    }
}