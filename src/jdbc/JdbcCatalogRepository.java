package jdbc;

import model.Cinema;
import model.Movie;
import model.Screen;
import model.Show;
import repository.CatalogRepository;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** MySQL JDBC persistence for movies, cinemas, screens, and shows. */
public class JdbcCatalogRepository implements CatalogRepository {
    private final JdbcConnectionManager connectionManager;

    public JdbcCatalogRepository(JdbcConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @Override
    public List<Movie> loadMovies() throws IOException {
        String sql = "SELECT movie_id, name, genre, language, duration, rating FROM movies ORDER BY movie_id";
        List<Movie> movies = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                movies.add(new Movie(
                        rs.getString("movie_id"),
                        rs.getString("name"),
                        rs.getString("genre"),
                        rs.getString("language"),
                        rs.getInt("duration"),
                        rs.getDouble("rating")
                ));
            }
            return movies;
        } catch (SQLException ex) {
            throw new IOException("Failed to load movies from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void saveMovie(Movie movie) throws IOException {
        String sql = "INSERT INTO movies (movie_id, name, genre, language, duration, rating) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, movie.getMovieId());
            stmt.setString(2, movie.getName());
            stmt.setString(3, movie.getGenre());
            stmt.setString(4, movie.getLanguage());
            stmt.setInt(5, movie.getDuration());
            stmt.setDouble(6, movie.getRating());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Movie ID already exists in MySQL: " + movie.getMovieId(), ex);
            }
            throw new IOException("Failed to save movie to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean updateMovie(Movie movie) throws IOException {
        String sql = "UPDATE movies SET name = ?, genre = ?, language = ?, duration = ?, rating = ? WHERE movie_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, movie.getName());
            stmt.setString(2, movie.getGenre());
            stmt.setString(3, movie.getLanguage());
            stmt.setInt(4, movie.getDuration());
            stmt.setDouble(5, movie.getRating());
            stmt.setString(6, movie.getMovieId());
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            throw new IOException("Failed to update movie in MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean deleteMovie(String movieId) throws IOException {
        String sql = "DELETE FROM movies WHERE movie_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, movieId);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Cannot delete movie " + movieId + " because scheduled shows reference it.", ex);
            }
            throw new IOException("Failed to delete movie from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<Cinema> loadCinemas() throws IOException {
        String sql = "SELECT cinema_id, name, location FROM cinemas ORDER BY cinema_id";
        List<Cinema> cinemas = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                cinemas.add(new Cinema(
                        rs.getString("cinema_id"),
                        rs.getString("name"),
                        rs.getString("location")
                ));
            }
            return cinemas;
        } catch (SQLException ex) {
            throw new IOException("Failed to load cinemas from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void saveCinema(Cinema cinema) throws IOException {
        String sql = "INSERT INTO cinemas (cinema_id, name, location) VALUES (?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, cinema.getCinemaId());
            stmt.setString(2, cinema.getName());
            stmt.setString(3, cinema.getLocation());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Cinema ID already exists in MySQL: " + cinema.getCinemaId(), ex);
            }
            throw new IOException("Failed to save cinema to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<Screen> loadScreens() throws IOException {
        String sql = "SELECT screen_id, total_seats, seat_layout FROM screens ORDER BY screen_id";
        List<Screen> screens = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                screens.add(new Screen(
                        rs.getString("screen_id"),
                        rs.getInt("total_seats"),
                        rs.getString("seat_layout")
                ));
            }
            return screens;
        } catch (SQLException ex) {
            throw new IOException("Failed to load screens from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void saveScreen(Screen screen) throws IOException {
        String sql = "INSERT INTO screens (screen_id, total_seats, seat_layout) VALUES (?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, screen.getScreenId());
            stmt.setInt(2, screen.getTotalSeats());
            stmt.setString(3, screen.getSeatLayout());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Screen ID already exists in MySQL: " + screen.getScreenId(), ex);
            }
            throw new IOException("Failed to save screen to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public List<Show> loadShows(
            Map<String, Movie> moviesById,
            Map<String, Cinema> cinemasById,
            Map<String, Screen> screensById) throws IOException {
        String sql = "SELECT show_id, movie_id, cinema_id, screen_id, show_date, show_time FROM shows ORDER BY show_id";
        List<Show> shows = new ArrayList<>();
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            while (rs.next()) {
                String showId = rs.getString("show_id");
                Movie movie = moviesById.get(rs.getString("movie_id"));
                Cinema cinema = cinemasById.get(rs.getString("cinema_id"));
                Screen screen = screensById.get(rs.getString("screen_id"));
                if (movie == null || cinema == null || screen == null) {
                    throw new IOException("Show " + showId + " references missing movie/cinema/screen in MySQL.");
                }
                shows.add(new Show(
                        showId, movie, cinema, screen,
                        rs.getString("show_date"),
                        rs.getString("show_time"),
                        screen.createSeats()
                ));
            }
            return shows;
        } catch (SQLException ex) {
            throw new IOException("Failed to load shows from MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void saveShow(Show show) throws IOException {
        String sql = "INSERT INTO shows (show_id, movie_id, cinema_id, screen_id, show_date, show_time) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, show.getShowId());
            stmt.setString(2, show.getMovie().getMovieId());
            stmt.setString(3, show.getCinema().getCinemaId());
            stmt.setString(4, show.getScreen().getScreenId());
            stmt.setString(5, show.getDate());
            stmt.setString(6, show.getTime());
            stmt.executeUpdate();
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Show ID already exists or references invalid movie/cinema/screen: " + show.getShowId(), ex);
            }
            throw new IOException("Failed to save show to MySQL: " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean deleteShow(String showId) throws IOException {
        String sql = "DELETE FROM shows WHERE show_id = ?";
        try (Connection conn = connectionManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, showId);
            return stmt.executeUpdate() > 0;
        } catch (SQLException ex) {
            if ("23000".equals(ex.getSQLState())) {
                throw new IOException("Cannot delete show " + showId + " because bookings reference it.", ex);
            }
            throw new IOException("Failed to delete show from MySQL: " + ex.getMessage(), ex);
        }
    }
}
