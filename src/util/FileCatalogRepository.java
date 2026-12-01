package util;

import model.Cinema;
import model.Movie;
import model.Screen;
import model.Show;
import repository.CatalogRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** CSV persistence for movies, cinemas, screens, and shows in fallback/local mode. */
public class FileCatalogRepository implements CatalogRepository {
    private static final String MOVIES_HEADER = "movie_id,name,genre,language,duration,rating";
    private static final String CINEMAS_HEADER = "cinema_id,name,location";
    private static final String SCREENS_HEADER = "screen_id,total_seats,seat_layout";
    private static final String SHOWS_HEADER = "show_id,movie_id,cinema_id,screen_id,show_date,show_time";

    private final Path moviesFile;
    private final Path cinemasFile;
    private final Path screensFile;
    private final Path showsFile;

    public FileCatalogRepository(Path dataDir) throws IOException {
        Path normalized = dataDir.toAbsolutePath().normalize();
        Files.createDirectories(normalized);
        this.moviesFile = CsvUtil.ensureCsvWithHeader(normalized.resolve("movies.csv"), MOVIES_HEADER);
        this.cinemasFile = CsvUtil.ensureCsvWithHeader(normalized.resolve("cinemas.csv"), CINEMAS_HEADER);
        this.screensFile = CsvUtil.ensureCsvWithHeader(normalized.resolve("screens.csv"), SCREENS_HEADER);
        this.showsFile = CsvUtil.ensureCsvWithHeader(normalized.resolve("shows.csv"), SHOWS_HEADER);
    }

    @Override
    public synchronized List<Movie> loadMovies() throws IOException {
        List<String> lines = Files.readAllLines(moviesFile, StandardCharsets.UTF_8);
        List<Movie> movies = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(line, 6, i + 1);
            movies.add(new Movie(
                    f.get(0), f.get(1), f.get(2), f.get(3),
                    Integer.parseInt(f.get(4)),
                    Double.parseDouble(f.get(5))
            ));
        }
        return movies;
    }

    @Override
    public synchronized void saveMovie(Movie movie) throws IOException {
        List<Movie> movies = loadMovies();
        for (Movie current : movies) {
            if (current.getMovieId().equalsIgnoreCase(movie.getMovieId())) {
                throw new IOException("Movie ID already exists: " + movie.getMovieId());
            }
        }
        movies.add(movie);
        writeMovies(movies);
    }

    @Override
    public synchronized boolean updateMovie(Movie movie) throws IOException {
        List<Movie> movies = loadMovies();
        for (int i = 0; i < movies.size(); i++) {
            if (movies.get(i).getMovieId().equalsIgnoreCase(movie.getMovieId())) {
                movies.set(i, movie);
                writeMovies(movies);
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean deleteMovie(String movieId) throws IOException {
        List<Movie> movies = loadMovies();
        boolean removed = movies.removeIf(m -> m.getMovieId().equalsIgnoreCase(movieId));
        if (removed) {
            writeMovies(movies);
        }
        return removed;
    }

    @Override
    public synchronized List<Cinema> loadCinemas() throws IOException {
        List<String> lines = Files.readAllLines(cinemasFile, StandardCharsets.UTF_8);
        List<Cinema> cinemas = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(line, 3, i + 1);
            cinemas.add(new Cinema(f.get(0), f.get(1), f.get(2)));
        }
        return cinemas;
    }

    @Override
    public synchronized void saveCinema(Cinema cinema) throws IOException {
        List<Cinema> cinemas = loadCinemas();
        for (Cinema current : cinemas) {
            if (current.getCinemaId().equalsIgnoreCase(cinema.getCinemaId())) {
                throw new IOException("Cinema ID already exists: " + cinema.getCinemaId());
            }
        }
        cinemas.add(cinema);
        StringBuilder sb = new StringBuilder(CINEMAS_HEADER).append(System.lineSeparator());
        for (Cinema c : cinemas) {
            sb.append(CsvUtil.toRow(c.getCinemaId(), c.getName(), c.getLocation())).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(cinemasFile, sb.toString(), "cinemas-");
    }

    @Override
    public synchronized List<Screen> loadScreens() throws IOException {
        List<String> lines = Files.readAllLines(screensFile, StandardCharsets.UTF_8);
        List<Screen> screens = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(line, 3, i + 1);
            screens.add(new Screen(f.get(0), Integer.parseInt(f.get(1)), f.get(2)));
        }
        return screens;
    }

    @Override
    public synchronized void saveScreen(Screen screen) throws IOException {
        List<Screen> screens = loadScreens();
        for (Screen current : screens) {
            if (current.getScreenId().equalsIgnoreCase(screen.getScreenId())) {
                throw new IOException("Screen ID already exists: " + screen.getScreenId());
            }
        }
        screens.add(screen);
        StringBuilder sb = new StringBuilder(SCREENS_HEADER).append(System.lineSeparator());
        for (Screen s : screens) {
            sb.append(CsvUtil.toRow(s.getScreenId(), Integer.toString(s.getTotalSeats()), s.getSeatLayout()))
                    .append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(screensFile, sb.toString(), "screens-");
    }

    @Override
    public synchronized List<Show> loadShows(
            Map<String, Movie> moviesById,
            Map<String, Cinema> cinemasById,
            Map<String, Screen> screensById) throws IOException {
        List<String> lines = Files.readAllLines(showsFile, StandardCharsets.UTF_8);
        List<Show> shows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(line, 6, i + 1);
            Movie movie = moviesById.get(f.get(1));
            Cinema cinema = cinemasById.get(f.get(2));
            Screen screen = screensById.get(f.get(3));
            if (movie == null || cinema == null || screen == null) {
                throw new IOException("Show " + f.get(0) + " references missing movie/cinema/screen.");
            }
            shows.add(new Show(f.get(0), movie, cinema, screen, f.get(4), f.get(5), screen.createSeats()));
        }
        return shows;
    }

    @Override
    public synchronized void saveShow(Show show) throws IOException {
        List<String> lines = Files.readAllLines(showsFile, StandardCharsets.UTF_8);
        List<List<String>> rows = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(lines.get(i), 6, i + 1);
            if (f.get(0).equalsIgnoreCase(show.getShowId())) {
                throw new IOException("Show ID already exists: " + show.getShowId());
            }
            rows.add(f);
        }
        rows.add(List.of(
                show.getShowId(),
                show.getMovie().getMovieId(),
                show.getCinema().getCinemaId(),
                show.getScreen().getScreenId(),
                show.getDate(),
                show.getTime()
        ));
        writeShowRows(rows);
    }

    @Override
    public synchronized boolean deleteShow(String showId) throws IOException {
        List<String> lines = Files.readAllLines(showsFile, StandardCharsets.UTF_8);
        List<List<String>> rows = new ArrayList<>();
        boolean removed = false;
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) {
                continue;
            }
            List<String> f = parseLineChecked(lines.get(i), 6, i + 1);
            if (f.get(0).equalsIgnoreCase(showId)) {
                removed = true;
            } else {
                rows.add(f);
            }
        }
        if (removed) {
            writeShowRows(rows);
        }
        return removed;
    }

    private void writeMovies(List<Movie> movies) throws IOException {
        StringBuilder sb = new StringBuilder(MOVIES_HEADER).append(System.lineSeparator());
        for (Movie m : movies) {
            sb.append(CsvUtil.toRow(
                    m.getMovieId(),
                    m.getName(),
                    m.getGenre(),
                    m.getLanguage(),
                    Integer.toString(m.getDuration()),
                    Double.toString(m.getRating())
            )).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(moviesFile, sb.toString(), "movies-");
    }

    private void writeShowRows(List<List<String>> rows) throws IOException {
        StringBuilder sb = new StringBuilder(SHOWS_HEADER).append(System.lineSeparator());
        for (List<String> row : rows) {
            sb.append(CsvUtil.toRow(row)).append(System.lineSeparator());
        }
        CsvUtil.atomicWriteString(showsFile, sb.toString(), "shows-");
    }

    private List<String> parseLineChecked(String line, int expectedFields, int displayLine) throws IOException {
        List<String> fields;
        try {
            fields = CsvUtil.parseLine(line);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Malformed CSV at line " + displayLine + ".", ex);
        }
        if (fields.size() != expectedFields) {
            throw new IOException("Expected " + expectedFields + " CSV fields at line " + displayLine + ".");
        }
        return fields;
    }
}
