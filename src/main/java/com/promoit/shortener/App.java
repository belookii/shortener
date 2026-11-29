package com.promoit.shortener;

import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class App {
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final LinkService linkService;
    private final Scanner scanner;
    private UUID currentUserId;

    public App(LinkService linkService, Scanner scanner) {
        this.linkService = linkService;
        this.scanner = scanner;
    }

    public static void main(String[] args) {
        AppConfig config = AppConfig.load();
        LinkRepository repository = new LinkRepository();
        NotificationService notifications = new NotificationService();
        LinkService linkService = new LinkService(config, repository, notifications, Clock.systemUTC());

        ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "link-cleanup");
            t.setDaemon(true);
            return t;
        });
        cleanupExecutor.scheduleAtFixedRate(() -> {
            try {
                linkService.cleanupExpired();
            } catch (Exception ignored) {
                // Cleanup should not stop the application.
            }
        }, config.getCleanupInterval().toSeconds(), config.getCleanupInterval().toSeconds(), TimeUnit.SECONDS);

        App app = new App(linkService, new Scanner(System.in));
        try {
            app.run();
        } finally {
            cleanupExecutor.shutdownNow();
        }
    }

    public void run() {
        printWelcome();
        while (true) {
            showNotifications();
            System.out.print("> ");
            if (!scanner.hasNextLine()) {
                System.out.println("\nВыход.");
                return;
            }
            String line = scanner.nextLine().trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\\s+", 2);
            String command = parts[0].toLowerCase();
            String args = parts.length > 1 ? parts[1].trim() : "";

            try {
                switch (command) {
                    case "help" -> printHelp();
                    case "newuser" -> createNewUser();
                    case "use" -> useUser(args);
                    case "whoami" -> whoAmI();
                    case "create" -> createLink(args);
                    case "list" -> listLinks();
                    case "open" -> openLink(args);
                    case "delete" -> deleteLink(args);
                    case "setlimit" -> setLimit(args);
                    case "notifications" -> showNotifications(true);
                    case "exit", "quit" -> {
                        System.out.println("До свидания!");
                        return;
                    }
                    default -> System.out.println("Неизвестная команда. Введите help для списка команд.");
                }
            } catch (IllegalArgumentException | IllegalStateException e) {
                System.out.println("Ошибка: " + e.getMessage());
            } catch (Exception e) {
                System.out.println("Неожиданная ошибка: " + e.getMessage());
            }
        }
    }

    private void printWelcome() {
        System.out.println("=== Сервис создания коротких ссылок ===");
        System.out.println("  Введите 'create <ваша ссылка>' для получения короткой ссылки");
        System.out.println("  Введите help для списка всех команд приложения");
        System.out.println("Текущая конфигурация приложения:");
        System.out.println("  Базовый URL в сокращенной ссылке=" + linkService.getConfig().getBaseUrl());
        System.out.println("  Время жизни сокращенной ссылки по умолчанию=" + linkService.getConfig().getDefaultTtl().toMinutes() + " мин");
        System.out.println("  Лимит переходов по сокращенной ссылке по умолчанию=" + linkService.getConfig().getDefaultMaxClicks());
    }

    private void printHelp() {
        System.out.println("Доступные команды:");
        System.out.println("  help                              - показать справку");
        System.out.println("  newuser                           - создать и переключиться на новый UUID пользователя");
        System.out.println("  use <uuid>                        - переключиться на существующий UUID пользователя");
        System.out.println("  whoami                            - показать текущий UUID пользователя");
        System.out.println("  create <url> [limit]              - создать короткую ссылку; при первом создании UUID генерируется автоматически; limit - опционально, кол-во возможных переходов по ссылке");
        System.out.println("  list                              - показать ссылки текущего пользователя");
        System.out.println("  open <code|shortUrl>              - перейти по короткой ссылке");
        System.out.println("  delete <code|shortUrl>            - удалить свою ссылку");
        System.out.println("  setlimit <code|shortUrl> <limit>  - изменить лимит переходов своей ссылки");
        System.out.println("  notifications                     - показать уведомления текущего пользователя");
        System.out.println("  exit                              - выйти");
        System.out.println("Примеры");
        System.out.println("  Создание короткой ссылки: create https://www.baeldung.com/java-9-http-client 5");
        System.out.println("  Переход по короткой ссылке: open clck.ru/5ecRSL");
        System.out.println("  Изменение лимита переходов по ссылке: setlimit 5ecRSL 10");
    }

    private void createNewUser() {
        currentUserId = UUID.randomUUID();
        System.out.println("Новый пользователь создан. UUID: " + currentUserId);
    }

    private void useUser(String arg) {
        if (arg.isBlank()) {
            throw new IllegalArgumentException("Укажите UUID. Пример: use 123e4567-e89b-12d3-a456-426614174000");
        }
        try {
            currentUserId = UUID.fromString(arg.trim());
            System.out.println("Текущий пользователь: " + currentUserId);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Некорректный UUID: " + arg);
        }
    }

    private void whoAmI() {
        if (currentUserId == null) {
            System.out.println("Пользователь еще не выбран. Он будет создан автоматически при первой команде create, или используйте newuser.");
            return;
        }
        System.out.println("Текущий пользователь: " + currentUserId);
    }

    private void createLink(String args) {
        if (args.isBlank()) {
            throw new IllegalArgumentException("Укажите URL. Пример: create https://example.com 10");
        }
        String[] parts = args.split("\\s+");
        String url = parts[0];
        Integer limit = null;
        if (parts.length >= 2) {
            limit = parsePositiveInt(parts[1], "limit");
        }
        if (parts.length > 2) {
            throw new IllegalArgumentException("Слишком много аргументов. Формат: create <url> [limit]");
        }

        boolean firstUser = currentUserId == null;
        if (currentUserId == null) {
            currentUserId = UUID.randomUUID();
            System.out.println("Создан UUID пользователя: " + currentUserId);
        }

        ShortLink link = linkService.createShortLink(currentUserId, url, limit, null);
        System.out.println("Короткая ссылка создана: " + linkService.formatShortUrl(link));
        System.out.println("Оригинальный URL: " + link.getOriginalUrl());
        System.out.println("Лимит переходов: " + link.getMaxClicks());
        System.out.println("Истекает: " + FORMATTER.format(link.getExpiresAt()));
        System.out.println("Владелец (UUID): " + link.getOwnerId());
        if (firstUser) {
            System.out.println("Сохраните UUID для управления этой ссылкой.");
        }
    }

    private void listLinks() {
        ensureUser();
        List<ShortLink> links = linkService.listUserLinks(currentUserId);
        if (links.isEmpty()) {
            System.out.println("У вас пока нет ссылок.");
            return;
        }
        System.out.println("Ваши ссылки:");
        for (ShortLink link : links) {
            System.out.println("- " + linkService.formatShortUrl(link)
                    + " | url=" + link.getOriginalUrl()
                    + " | clicks=" + link.getClickCount() + "/" + link.getMaxClicks()
                    + " | expires=" + FORMATTER.format(link.getExpiresAt())
                    + " | status=" + link.status(java.time.Instant.now()));
        }
    }

    private void openLink(String arg) {
        if (arg.isBlank()) {
            throw new IllegalArgumentException("Укажите код или короткую ссылку. Пример: open AbCd12");
        }
        String url = linkService.openLink(arg);
        System.out.println("Переход выполнен: " + url);
    }

    private void deleteLink(String arg) {
        ensureUser();
        if (arg.isBlank()) {
            throw new IllegalArgumentException("Укажите код или короткую ссылку. Пример: delete AbCd12");
        }
        boolean deleted = linkService.deleteLink(currentUserId, arg);
        if (deleted) {
            System.out.println("Ссылка удалена.");
        } else {
            System.out.println("Ссылка не найдена или принадлежит другому пользователю.");
        }
    }

    private void setLimit(String args) {
        ensureUser();
        if (args.isBlank()) {
            throw new IllegalArgumentException("Формат: setlimit <code|shortUrl> <limit>");
        }
        String[] parts = args.split("\\s+");
        if (parts.length != 2) {
            throw new IllegalArgumentException("Формат: setlimit <code|shortUrl> <limit>");
        }
        int limit = parsePositiveInt(parts[1], "limit");
        ShortLink link = linkService.updateLimit(currentUserId, parts[0], limit);
        System.out.println("Лимит обновлен: " + linkService.formatShortUrl(link)
                + " | clicks=" + link.getClickCount() + "/" + link.getMaxClicks()
                + " | status=" + link.status(java.time.Instant.now()));
    }

    private void showNotifications() {
        showNotifications(false);
    }

    private void showNotifications(boolean explicit) {
        if (currentUserId == null) {
            if (explicit) {
                System.out.println("Пользователь не выбран.");
            }
            return;
        }
        List<String> notes = linkService.drainNotifications(currentUserId);
        if (notes.isEmpty()) {
            if (explicit) {
                System.out.println("Новых уведомлений нет.");
            }
            return;
        }
        System.out.println("Уведомления:");
        for (String note : notes) {
            System.out.println(" - " + note);
        }
    }

    private void ensureUser() {
        if (currentUserId == null) {
            throw new IllegalArgumentException("Сначала создайте или выберите пользователя: newuser или use <uuid>.");
        }
    }

    private int parsePositiveInt(String value, String name) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Параметр " + name + " должен быть положительным целым числом.");
        }
    }

    private long parsePositiveLong(String value, String name) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed <= 0) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Параметр " + name + " должен быть положительным целым числом.");
        }
    }
}
