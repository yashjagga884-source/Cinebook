package manager;

import model.Booking;
import model.Cinema;
import model.Movie;
import model.Screen;
import model.Show;
import repository.CatalogRepository;
import util.ValidationUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Manages movies, cinemas, screens, shows, search, and admin catalog updates. */
public class CatalogManager {
    private final CatalogRepository repository;
    private final Map<String, Movie> moviesById = new LinkedHashMap<>();
    private final Map<String, Cinema> cinemasById = new LinkedHashMap<>();
    private final Map<String, Screen> screensById = new LinkedHashMap<>();
    private final Map<String, Show> showsById = new LinkedHashMap<>();

    public CatalogManager(CatalogRepository repository) {
        this.repository = repository;
    }

    public synchronized void loadOrSeedSampleData() throws IOException {
        moviesById.clear();
        cinemasById.clear();
        screensById.clear();
        showsById.clear();

        if (repository == null) {
            seedInMemoryDefaults();
            return;
        }

        List<Cinema> loadedCinemas = repository.loadCinemas();
        List<Screen> loadedScreens = repository.loadScreens();
        List<Movie> loadedMovies = repository.loadMovies();

        if (loadedCinemas.isEmpty()) {
            for (Cinema c : defaultCinemas()) {
                repository.saveCinema(c);
            }
            loadedCinemas = repository.loadCinemas();
        }
        if (loadedScreens.isEmpty()) {
            for (Screen s : defaultScreens()) {
                repository.saveScreen(s);
            }
            loadedScreens = repository.loadScreens();
        }
        if (loadedMovies.isEmpty()) {
            for (Movie m : defaultMovies()) {
                repository.saveMovie(m);
            }
            loadedMovies = repository.loadMovies();
        }

        for (Cinema c : loadedCinemas) cinemasById.put(c.getCinemaId(), c);
        for (Screen s : loadedScreens) screensById.put(s.getScreenId(), s);
        for (Movie m : loadedMovies) moviesById.put(m.getMovieId(), m);

        List<Show> loadedShows = repository.loadShows(moviesById, cinemasById, screensById);
        if (loadedShows.isEmpty() && hasDefaultCatalogIds()) {
            for (Show s : defaultShows()) {
                repository.saveShow(s);
            }
            loadedShows = repository.loadShows(moviesById, cinemasById, screensById);
        }
        for (Show s : loadedShows) showsById.put(s.getShowId(), s);
    }

    private boolean hasDefaultCatalogIds() {
        return moviesById.containsKey("MOV001") && cinemasById.containsKey("CIN001") && screensById.containsKey("SCR001");
    }

    private void seedInMemoryDefaults() {
        for (Cinema c : defaultCinemas()) cinemasById.put(c.getCinemaId(), c);
        for (Screen s : defaultScreens()) screensById.put(s.getScreenId(), s);
        for (Movie m : defaultMovies()) moviesById.put(m.getMovieId(), m);
        for (Show s : defaultShows()) showsById.put(s.getShowId(), s);
    }

    private List<Cinema> defaultCinemas() {
        return List.of(
                new Cinema("CIN001", "PVR", "Mumbai"),
                new Cinema("CIN002", "INOX", "Delhi")
        );
    }

    private List<Screen> defaultScreens() {
        return List.of(
                new Screen("SCR001", 40, "5x8"),
                new Screen("SCR002", 30, "5x6")
        );
    }

    private List<Movie> defaultMovies() {
        return List.of(
                new Movie("MOV001", "Interstellar", "Sci-Fi", "English", 169, 8.8),
                new Movie("MOV002", "The Dark Knight", "Action", "English", 152, 9.0),
                new Movie("MOV003", "Inception", "Sci-Fi", "English", 148, 8.8),
                new Movie("MOV004", "Avengers", "Action", "English", 143, 8.0),
                new Movie("MOV005", "Spider-Man", "Action", "English", 121, 7.5)
        );
    }

    private List<Show> defaultShows() {
        Movie m1 = moviesById.get("MOV001"), m2 = moviesById.get("MOV002"), m3 = moviesById.get("MOV003");
        Movie m4 = moviesById.get("MOV004"), m5 = moviesById.get("MOV005");
        Cinema c1 = cinemasById.get("CIN001"), c2 = cinemasById.get("CIN002");
        Screen s1 = screensById.get("SCR001"), s2 = screensById.get("SCR002");
        return List.of(
                new Show("SH001", m1, c1, s1, "28-09-2026", "07:30 PM", s1.createSeats()),
                new Show("SH002", m2, c1, s2, "28-09-2026", "05:00 PM", s2.createSeats()),
                new Show("SH003", m3, c2, s1, "29-09-2026", "03:00 PM", s1.createSeats()),
                new Show("SH004", m4, c2, s2, "29-09-2026", "07:30 PM", s2.createSeats()),
                new Show("SH005", m5, c1, s1, "30-09-2026", "06:00 PM", s1.createSeats())
        );
    }

    public synchronized List<Movie> searchMovies(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        return moviesById.values().stream()
                .filter(m -> m.getName().toLowerCase(Locale.ROOT).contains(needle)
                        || m.getGenre().toLowerCase(Locale.ROOT).contains(needle)
                        || m.getLanguage().toLowerCase(Locale.ROOT).contains(needle))
                .collect(Collectors.toList());
    }

    public synchronized Movie addMovie(
            String movieId, String name, String genre, String language, int duration, double rating)
            throws IOException {
        String id = (movieId == null || movieId.isBlank()) ? nextId("MOV", moviesById) : ValidationUtil.normalizeId(movieId);
        if (moviesById.containsKey(id)) {
            throw new IllegalArgumentException("Movie ID already exists: " + id);
        }
        validateMovieFields(name, genre, language, duration, rating);
        Movie movie = new Movie(id, name.trim(), genre.trim(), language.trim(), duration, rating);
        if (repository != null) {
            repository.saveMovie(movie);
        }
        moviesById.put(id, movie);
        return movie;
    }

    public synchronized Movie updateMovie(
            String movieId, String name, String genre, String language, int duration, double rating)
            throws IOException {
        String id = ValidationUtil.normalizeId(movieId);
        Movie existing = moviesById.get(id);
        if (existing == null) {
            throw new IllegalArgumentException("Movie not found: " + movieId);
        }
        validateMovieFields(name, genre, language, duration, rating);
        Movie updated = new Movie(id, name.trim(), genre.trim(), language.trim(), duration, rating);
        if (repository != null && !repository.updateMovie(updated)) {
            throw new IOException("Movie not found in storage: " + id);
        }
        existing.setName(updated.getName());
        existing.setGenre(updated.getGenre());
        existing.setLanguage(updated.getLanguage());
        existing.setDuration(updated.getDuration());
        existing.setRating(updated.getRating());
        return existing;
    }

    public synchronized boolean deleteMovie(String movieId) throws IOException {
        String id = ValidationUtil.normalizeId(movieId);
        if (!moviesById.containsKey(id)) {
            return false;
        }
        boolean hasShows = showsById.values().stream().anyMatch(s -> s.getMovie().getMovieId().equalsIgnoreCase(id));
        if (hasShows) {
            throw new IllegalArgumentException("Cannot delete movie " + id + " while shows are scheduled for it.");
        }
        if (repository != null && !repository.deleteMovie(id)) {
            return false;
        }
        moviesById.remove(id);
        return true;
    }

    public synchronized Cinema addCinema(String cinemaId, String name, String location) throws IOException {
        String id = (cinemaId == null || cinemaId.isBlank()) ? nextId("CIN", cinemasById) : ValidationUtil.normalizeId(cinemaId);
        if (cinemasById.containsKey(id)) {
            throw new IllegalArgumentException("Cinema ID already exists: " + id);
        }
        if (isBlank(name) || isBlank(location)) {
            throw new IllegalArgumentException("Cinema name and location are required.");
        }
        Cinema cinema = new Cinema(id, name.trim(), location.trim());
        if (repository != null) {
            repository.saveCinema(cinema);
        }
        cinemasById.put(id, cinema);
        return cinema;
    }

    public synchronized Screen addScreen(String screenId, int totalSeats, String seatLayout) throws IOException {
        String id = (screenId == null || screenId.isBlank()) ? nextId("SCR", screensById) : ValidationUtil.normalizeId(screenId);
        if (screensById.containsKey(id)) {
            throw new IllegalArgumentException("Screen ID already exists: " + id);
        }
        if (!ValidationUtil.isValidSeatLayout(seatLayout)) {
            throw new IllegalArgumentException("Seat layout must use ROWSxCOLS format (for example 5x8).");
        }
        if (totalSeats <= 0) {
            throw new IllegalArgumentException("Total seats must be positive.");
        }
        String normalizedLayout = seatLayout.trim().toLowerCase(Locale.ROOT);
        Screen screen = new Screen(id, totalSeats, normalizedLayout);
        if (repository != null) {
            repository.saveScreen(screen);
        }
        screensById.put(id, screen);
        return screen;
    }

    public synchronized Show addShow(
            String showId, String movieId, String cinemaId, String screenId, String date, String time)
            throws IOException {
        String id = (showId == null || showId.isBlank()) ? nextId("SH", showsById) : ValidationUtil.normalizeId(showId);
        if (showsById.containsKey(id)) {
            throw new IllegalArgumentException("Show ID already exists: " + id);
        }
        Movie movie = findMovie(movieId);
        Cinema cinema = findCinema(cinemaId);
        Screen screen = findScreen(screenId);
        if (movie == null) throw new IllegalArgumentException("Movie not found: " + movieId);
        if (cinema == null) throw new IllegalArgumentException("Cinema not found: " + cinemaId);
        if (screen == null) throw new IllegalArgumentException("Screen not found: " + screenId);
        if (isBlank(date) || isBlank(time)) {
            throw new IllegalArgumentException("Show date and time are required.");
        }
        Show show = new Show(id, movie, cinema, screen, date.trim(), time.trim(), screen.createSeats());
        if (repository != null) {
            repository.saveShow(show);
        }
        showsById.put(id, show);
        return show;
    }

    public synchronized boolean deleteShow(String showId, List<Booking> existingBookings) throws IOException {
        String id = ValidationUtil.normalizeId(showId);
        if (!showsById.containsKey(id)) {
            return false;
        }
        boolean hasBookings = existingBookings.stream()
                .anyMatch(b -> b.getShow().getShowId().equalsIgnoreCase(id));
        if (hasBookings) {
            throw new IllegalArgumentException("Cannot delete show " + id + " because bookings reference it.");
        }
        if (repository != null && !repository.deleteShow(id)) {
            return false;
        }
        showsById.remove(id);
        return true;
    }

    private void validateMovieFields(String name, String genre, String language, int duration, double rating) {
        if (isBlank(name) || isBlank(genre) || isBlank(language)) {
            throw new IllegalArgumentException("Movie name, genre, and language are required.");
        }
        if (duration <= 0) {
            throw new IllegalArgumentException("Movie duration must be positive.");
        }
        if (rating < 0.0 || rating > 10.0) {
            throw new IllegalArgumentException("Movie rating must be between 0.0 and 10.0.");
        }
    }

    private static String nextId(String prefix, Map<String, ?> map) {
        int max = 0;
        for (String key : map.keySet()) {
            if (key.startsWith(prefix)) {
                try {
                    max = Math.max(max, Integer.parseInt(key.substring(prefix.length())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return String.format("%s%03d", prefix, max + 1);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public synchronized List<Movie> getMovies() { return Collections.unmodifiableList(new ArrayList<>(moviesById.values())); }
    public synchronized List<Cinema> getCinemas() { return Collections.unmodifiableList(new ArrayList<>(cinemasById.values())); }
    public synchronized List<Screen> getScreens() { return Collections.unmodifiableList(new ArrayList<>(screensById.values())); }
    public synchronized List<Show> getShows() { return Collections.unmodifiableList(new ArrayList<>(showsById.values())); }

    public synchronized Map<String, Movie> getMoviesById() { return Collections.unmodifiableMap(new LinkedHashMap<>(moviesById)); }
    public synchronized Map<String, Cinema> getCinemasById() { return Collections.unmodifiableMap(new LinkedHashMap<>(cinemasById)); }
    public synchronized Map<String, Screen> getScreensById() { return Collections.unmodifiableMap(new LinkedHashMap<>(screensById)); }
    public synchronized Map<String, Show> getShowsById() { return Collections.unmodifiableMap(new LinkedHashMap<>(showsById)); }

    public synchronized Movie findMovie(String movieId) {
        return movieId == null ? null : moviesById.get(ValidationUtil.normalizeId(movieId));
    }

    public synchronized Cinema findCinema(String cinemaId) {
        return cinemaId == null ? null : cinemasById.get(ValidationUtil.normalizeId(cinemaId));
    }

    public synchronized Screen findScreen(String screenId) {
        return screenId == null ? null : screensById.get(ValidationUtil.normalizeId(screenId));
    }

    public synchronized Show findShow(String showId) {
        return showId == null ? null : showsById.get(ValidationUtil.normalizeId(showId));
    }
}
