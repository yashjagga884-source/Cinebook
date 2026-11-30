package repository;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import model.Cinema;
import model.Movie;
import model.Screen;
import model.Show;

/** Persistence contract for movies, cinemas, screens, and shows. */
public interface CatalogRepository {
    List<Movie> loadMovies() throws IOException;

    void saveMovie(Movie movie) throws IOException;

    boolean updateMovie(Movie movie) throws IOException;

    boolean deleteMovie(String movieId) throws IOException;

    List<Cinema> loadCinemas() throws IOException;

    void saveCinema(Cinema cinema) throws IOException;

    List<Screen> loadScreens() throws IOException;

    void saveScreen(Screen screen) throws IOException;

    List<Show> loadShows(
            Map<String, Movie> moviesById,
            Map<String, Cinema> cinemasById,
            Map<String, Screen> screensById) throws IOException;

    void saveShow(Show show) throws IOException;

    boolean deleteShow(String showId) throws IOException;
}
